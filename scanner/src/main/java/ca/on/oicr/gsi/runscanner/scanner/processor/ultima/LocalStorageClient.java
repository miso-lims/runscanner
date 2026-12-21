package ca.on.oicr.gsi.runscanner.scanner.processor.ultima;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.CRC32C;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Lists and reads Ultima run output in a local filesystem directory. */
public class LocalStorageClient implements UltimaStorageClient {

  private static final Logger log = LoggerFactory.getLogger(LocalStorageClient.class);

  /** Mimics: ls {path} */
  @Override
  public List<UltimaStorageEntry> ls(String path) throws IOException {
    Path dir = Paths.get(path);
    List<Path> children;
    try (Stream<Path> stream = Files.list(dir)) {
      children = stream.toList();
    }
    List<UltimaStorageEntry> entries = new ArrayList<>();
    for (Path child : children) {
      entries.add(new LocalStorageEntry(child));
    }
    return entries;
  }

  /** Mimics: ls -RL {path}. Includes files and directories, but not {path} itself. */
  @Override
  public List<UltimaStorageEntry> lsRecursive(String path) throws IOException {
    Path dir = Paths.get(path);
    List<Path> descendants;
    try (Stream<Path> stream = Files.walk(dir, FileVisitOption.FOLLOW_LINKS)) {
      descendants = stream.filter(p -> !p.equals(dir)).toList();
    } catch (UncheckedIOException e) {
      // Unwrap so the caller marks the pipeline run SCAN_ERROR
      throw e.getCause();
    }
    List<UltimaStorageEntry> entries = new ArrayList<>();
    for (Path descendant : descendants) {
      entries.add(new LocalStorageEntry(descendant));
    }
    return entries;
  }

  @Override
  public String readFile(String path) throws IOException {
    return Files.readString(Paths.get(path));
  }

  private static class LocalStorageEntry implements UltimaStorageEntry {
    private final Path path;
    private final boolean directory;
    private final long size;
    private final Instant createdTime;
    private final Instant modifiedTime;

    LocalStorageEntry(Path path) throws IOException {
      this.path = path;
      this.directory = Files.isDirectory(path);
      if (directory) {
        this.size = 0;
        this.createdTime = null;
        this.modifiedTime = null;
      } else {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
        this.size = attributes.size();
        this.modifiedTime = attributes.lastModifiedTime().toInstant();
        this.createdTime = attributes.creationTime().toInstant();
      }
    }

    private static String computeCrc32cBase64Checksum(Path path) throws IOException {
      // Same format GCS reports: base64 of the CRC32C as 4 big-endian bytes
      CRC32C crc32c = new CRC32C();
      byte[] buffer = new byte[8192];
      try (InputStream in = Files.newInputStream(path)) {
        int read;
        while ((read = in.read(buffer)) != -1) {
          crc32c.update(buffer, 0, read);
        }
      }
      byte[] checksum = ByteBuffer.allocate(4).putInt((int) crc32c.getValue()).array();
      return Base64.getEncoder().encodeToString(checksum);
    }

    @Override
    public boolean isDirectory() {
      return directory;
    }

    @Override
    public String getName() {
      return path.getFileName().toString();
    }

    @Override
    public String getFullPath() {
      String fullPath = path.toAbsolutePath().toString();
      // Folder paths end with '/', as expected by UltimaStorageEntry
      return directory ? fullPath + "/" : fullPath;
    }

    @Override
    public URI getPath() {
      return path.toAbsolutePath().toUri();
    }

    @Override
    public long getSize() {
      return size;
    }

    @Override
    public String getCrc32cBase64Checksum() throws IOException {
      // Computed on demand: listings include files that are never used, e.g. multi-GB CRAMs
      return directory ? null : computeCrc32cBase64Checksum(path);
    }

    @Override
    public Instant getCreatedTime() {
      // Some local filesystems don't expose a reliable creation time; fall back to modified time
      return createdTime != null ? createdTime : modifiedTime;
    }

    @Override
    public Instant getModifiedTime() {
      return modifiedTime;
    }
  }
}
