package ca.on.oicr.gsi.runscanner.scanner.processor.ultima;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;

/** One file or folder returned by an {@link UltimaStorageClient} listing. */
public interface UltimaStorageEntry {
  boolean isDirectory();

  /** The last path segment (folder/file name), with no trailing slash. */
  String getName();

  /**
   * The full path for this entry, which can be passed back to {@link UltimaStorageClient}. Folder
   * paths end with '/'; file paths don't.
   */
  String getFullPath();

  /** The structured path to store on the resulting DTO. */
  URI getPath();

  long getSize();

  /**
   * Base64 CRC32C checksum, or null if unavailable. May read the whole file, so only call it for
   * entries that are actually used.
   */
  String getCrc32cBase64Checksum() throws IOException;

  Instant getCreatedTime();

  Instant getModifiedTime();
}
