package ca.on.oicr.gsi.runscanner.scanner.processor;

import static org.junit.Assert.assertEquals;

import ca.on.oicr.gsi.runscanner.dto.type.Platform;
import ca.on.oicr.gsi.runscanner.scanner.processor.RunProcessor.Builder;
import java.io.File;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Processors that list runs from a directory skip a root that cannot be listed and report it. */
public class UnlistableRootTest {
  @Rule public TemporaryFolder temporary = new TemporaryFolder();

  private void assertSkipsUnlistableRoot(RunProcessor processor) {
    // listFiles returns null for a path that does not exist, as it does for an I/O error
    File missing = new File(temporary.getRoot(), "notYetMounted");

    assertEquals(0, processor.getRunsFromRoot(missing).count());
    assertEquals(Double.valueOf(1), IlluminaProcessorTest.noRunsInRoot(missing));
  }

  @Test
  public void testDefaultPacBio() {
    assertSkipsUnlistableRoot(
        new DefaultPacBio(new Builder(Platform.PACBIO, "unittest", null), "http://example.com"));
  }

  @Test
  public void testV2PacBio() {
    assertSkipsUnlistableRoot(
        new V2PacBioProcessor(new Builder(Platform.PACBIO, "unittest", null)));
  }

  @Test
  public void testTesting() {
    assertSkipsUnlistableRoot(new Testing(new Builder(Platform.PACBIO, "testing", null)));
  }
}
