package ca.on.oicr.gsi.runscanner.scanner.processor.ultima;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import com.google.cloud.storage.StorageOptions;
import io.prometheus.metrics.core.metrics.Counter;
import io.prometheus.metrics.core.metrics.Gauge;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GoogleBucketStorageClient implements UltimaStorageClient {

  private static final Logger log = LoggerFactory.getLogger(GoogleBucketStorageClient.class);
  private static final List<String> GCS_SCOPES =
      List.of("https://www.googleapis.com/auth/cloud-platform");

  private static final Counter gcs_request_failed =
      Counter.builder()
          .name("runscanner_gcs_failed_request")
          .help("Number of failed requests made by the Google Cloud Storage client.")
          .labelNames("bucket")
          .register();

  private static final Gauge gcs_consecutive_failures =
      Gauge.builder()
          .name("runscanner_gcs_consecutive_failures")
          .help(
              "Number of Google Cloud Storage requests that have failed since the last successful request.")
          .labelNames("bucket")
          .register();

  private static final Gauge gcs_last_success_time =
      Gauge.builder()
          .name("runscanner_gcs_last_success_timestamp_seconds")
          .help("The epoch time of the last successful Google Cloud Storage request.")
          .labelNames("bucket")
          .register();

  private static final Counter gcs_file_read_failed =
      Counter.builder()
          .name("runscanner_gcs_failed_file_read")
          .help("Number of Google Cloud Storage files that could not be read.")
          .labelNames("bucket")
          .register();

  private static final Counter gcs_ls_requests =
      Counter.builder()
          .name("runscanner_gcs_ls_requests")
          .help(
              "Total number of Google Cloud Storage list (ls) requests made, successful or failed.")
          .labelNames("bucket")
          .register();

  private static final Counter gcs_cat_requests =
      Counter.builder()
          .name("runscanner_gcs_cat_requests")
          .help(
              "Total number of Google Cloud Storage file read (cat) requests made, successful or failed.")
          .labelNames("bucket")
          .register();

  private final Storage storage;

  public GoogleBucketStorageClient(String googleCredentialsFile) throws IOException {
    GoogleCredentials credentials;
    try (FileInputStream keyStream = new FileInputStream(googleCredentialsFile)) {
      credentials = GoogleCredentials.fromStream(keyStream).createScoped(GCS_SCOPES);
    }
    this.storage = StorageOptions.newBuilder().setCredentials(credentials).build().getService();
  }

  GoogleBucketStorageClient(Storage storage) {
    this.storage = storage;
  }

  /** Mimics: gcloud storage ls {gcsPath} */
  @Override
  public List<UltimaStorageEntry> ls(String gcsPath) throws IOException {
    return list(gcsPath, false);
  }

  /**
   * Mimics: gcloud storage ls -r {gcsPath}. Every object under the path is returned in one
   * (paginated) listing. Folder entries are built from the objects' names.
   */
  @Override
  public List<UltimaStorageEntry> lsRecursive(String gcsPath) throws IOException {
    return list(gcsPath, true);
  }

  private List<UltimaStorageEntry> list(String gcsPath, boolean recursive) throws IOException {
    String[] parts = parseGcsPath(gcsPath);
    String bucket = parts[0];
    String runPath = parts[1];

    List<Storage.BlobListOption> options = new ArrayList<>();
    if (!runPath.isEmpty()) {
      options.add(Storage.BlobListOption.prefix(runPath));
    }
    if (!recursive) {
      // delimiter("/") makes the listing non-recursive: objects whose names contain a '/' after
      // the prefix are collapsed into virtual directory entries rather than being enumerated.
      options.add(Storage.BlobListOption.delimiter("/"));
    }

    List<UltimaStorageEntry> entries = new ArrayList<>();
    Set<String> folderNames = new HashSet<>();
    try {
      gcs_ls_requests.labelValues(bucket).inc();
      for (Blob blob :
          storage.list(bucket, options.toArray(new Storage.BlobListOption[0])).iterateAll()) {
        String name = blob.getName();
        // The placeholder object for the listed path itself isn't an entry under the path
        if (name.equals(runPath)) continue;
        if (recursive) {
          addFolders(bucket, runPath, name, folderNames, entries);
        }
        // A recursive listing gets folders from object names, so skip folder placeholder objects
        if (!recursive || !name.endsWith("/")) {
          entries.add(new GcsStorageEntry(blob));
        }
      }
    } catch (StorageException e) {
      gcs_request_failed.labelValues(bucket).inc();
      gcs_consecutive_failures.labelValues(bucket).inc();
      throw new IOException("Failed to list GCS path: " + gcsPath, e);
    }
    gcs_consecutive_failures.labelValues(bucket).set(0);
    gcs_last_success_time.labelValues(bucket).set(Instant.now().getEpochSecond());
    return entries;
  }

  /** Adds an entry for each folder in the object's name under runPath, if not already added. */
  private static void addFolders(
      String bucket,
      String runPath,
      String name,
      Set<String> folderNames,
      List<UltimaStorageEntry> entries) {
    int slashIdx = name.indexOf('/', runPath.length());
    while (slashIdx >= 0) {
      String folderName = name.substring(0, slashIdx + 1);
      if (folderNames.add(folderName)) {
        entries.add(new GcsStorageEntry(BlobInfo.newBuilder(bucket, folderName).build()));
      }
      slashIdx = name.indexOf('/', slashIdx + 1);
    }
  }

  /** Mimics: gcloud storage cat {gcsPath} */
  @Override
  public String readFile(String gcsPath) throws IOException {
    // gcsPath is "bucket/path/to/file" as returned by GcsStorageEntry.getFullPath()
    int slashIdx = gcsPath.indexOf('/');
    if (slashIdx < 0 || slashIdx == gcsPath.length() - 1) {
      throw new IOException("Not a GCS file path: " + gcsPath);
    }
    String bucket = gcsPath.substring(0, slashIdx);
    String blobName = gcsPath.substring(slashIdx + 1);

    byte[] content;
    try {
      gcs_cat_requests.labelValues(bucket).inc();
      content = storage.readAllBytes(BlobId.of(bucket, blobName));
    } catch (StorageException e) {
      gcs_file_read_failed.labelValues(bucket).inc();
      throw new IOException("Failed to read GCS file: " + gcsPath, e);
    }
    return new String(content, StandardCharsets.UTF_8);
  }

  private static String[] parseGcsPath(String gcsPath) {
    // Paths are passed as "bucket", "bucket/runFolder/", or "bucket/runFolder/barcodeFolder/".
    // Split on the first '/' to separate the bucket name from the rest of the path, if present.
    int slashIdx = gcsPath.indexOf('/');
    if (slashIdx < 0) {
      return new String[] {gcsPath, ""};
    }
    String bucket = gcsPath.substring(0, slashIdx);
    String runPath = gcsPath.substring(slashIdx + 1);
    // GCS prefix-based listing treats a trailing '/' as a directory boundary. Without it, a prefix
    // of "seq" would also match "seq2/", "seq-old/", etc.
    if (!runPath.isEmpty() && !runPath.endsWith("/")) {
      runPath = runPath + "/";
    }
    return new String[] {bucket, runPath};
  }

  private static String extractFolderName(String blobName) {
    // GCS dir blobs have a trailing '/'. Strip it, then take everything after the last '/' to get
    // folder name
    String[] blobNameParts = blobName.split("/");
    return blobNameParts[blobNameParts.length - 1];
  }

  private static class GcsStorageEntry implements UltimaStorageEntry {
    private final BlobInfo blob;
    private final URI path;

    GcsStorageEntry(BlobInfo blob) {
      this.blob = blob;
      try {
        this.path = new URI("gs", blob.getBucket(), "/" + blob.getName(), null);
      } catch (URISyntaxException e) {
        throw new IllegalStateException(e);
      }
    }

    @Override
    public boolean isDirectory() {
      // Prefixes from a delimiter listing, and folders built from object names (ending in '/')
      return blob.isDirectory() || blob.getName().endsWith("/");
    }

    @Override
    public String getName() {
      return extractFolderName(blob.getName());
    }

    @Override
    public String getFullPath() {
      return blob.getBucket() + "/" + blob.getName();
    }

    @Override
    public URI getPath() {
      return path;
    }

    @Override
    public long getSize() {
      // Folders built from object names have no size
      return blob.getSize() == null ? 0 : blob.getSize();
    }

    @Override
    public String getCrc32cBase64Checksum() {
      return blob.getCrc32c();
    }

    @Override
    public Instant getCreatedTime() {
      return blob.getCreateTimeOffsetDateTime() == null
          ? null
          : blob.getCreateTimeOffsetDateTime().toInstant();
    }

    @Override
    public Instant getModifiedTime() {
      return blob.getUpdateTimeOffsetDateTime() == null
          ? null
          : blob.getUpdateTimeOffsetDateTime().toInstant();
    }
  }
}
