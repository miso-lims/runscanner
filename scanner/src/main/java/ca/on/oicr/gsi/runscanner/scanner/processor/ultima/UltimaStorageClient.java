package ca.on.oicr.gsi.runscanner.scanner.processor.ultima;

import java.io.IOException;
import java.util.List;

/**
 * Lists the contents of a directory-like path for Ultima run output, whether backed by a Google
 * Cloud Storage bucket or a local filesystem directory.
 */
public interface UltimaStorageClient {

  /** Lists the immediate children (files and folders) of a path. */
  List<UltimaStorageEntry> ls(String path) throws IOException;

  /**
   * Lists every entry under a path, at any depth, in a single request where the backend allows it.
   * Files are always included. Folders are included only where the backend has them as real entries
   * (local directories, GCS folder placeholder objects); GCS otherwise has no folders, so callers
   * should derive the folder structure from each file's {@link UltimaStorageEntry#getFullPath()}.
   */
  List<UltimaStorageEntry> lsRecursive(String path) throws IOException;

  /**
   * Reads the full contents of a file as UTF-8 text.
   *
   * @param path the file's full path, as returned by {@link UltimaStorageEntry#getFullPath()}
   */
  String readFile(String path) throws IOException;
}
