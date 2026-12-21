package ca.on.oicr.gsi.runscanner.scanner.processor.ultima;

import java.io.IOException;
import java.util.List;

/** Lists and reads Ultima run output in a directory-like storage location. */
public interface UltimaStorageClient {

  /** Lists the immediate children (files and folders) of a path, in no particular order. */
  List<UltimaStorageEntry> ls(String path) throws IOException;

  /**
   * Lists every file and folder under a path, at any depth, in no particular order. Every folder
   * under the path is included, even if it is empty. The path itself is not included.
   */
  List<UltimaStorageEntry> lsRecursive(String path) throws IOException;

  /**
   * Reads the full contents of a file as UTF-8 text.
   *
   * @param path the file's full path, as returned by {@link UltimaStorageEntry#getFullPath()}
   */
  String readFile(String path) throws IOException;
}
