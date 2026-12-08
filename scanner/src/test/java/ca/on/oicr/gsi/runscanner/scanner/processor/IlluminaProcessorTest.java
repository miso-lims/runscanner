package ca.on.oicr.gsi.runscanner.scanner.processor;

import static org.junit.Assert.assertEquals;

import ca.on.oicr.gsi.runscanner.dto.IlluminaNotificationDto;
import ca.on.oicr.gsi.runscanner.dto.NotificationDto;
import ca.on.oicr.gsi.runscanner.dto.type.Platform;
import ca.on.oicr.gsi.runscanner.scanner.processor.RunProcessor.Builder;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import io.prometheus.metrics.model.snapshots.GaugeSnapshot;
import io.prometheus.metrics.model.snapshots.GaugeSnapshot.GaugeDataPointSnapshot;
import io.prometheus.metrics.model.snapshots.MetricSnapshot;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.TimeZone;
import java.util.stream.Collectors;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class IlluminaProcessorTest extends AbstractProcessorTest {
  private final DefaultIllumina instance =
      new DefaultIllumina(new Builder(Platform.ILLUMINA, "unittest", null), true, true);

  @Rule public TemporaryFolder root = new TemporaryFolder();

  public IlluminaProcessorTest() {
    super(IlluminaNotificationDto.class);
  }

  @Test
  public void testGetRunsFromRootSortsMixedDateFormatsOldestFirst() throws IOException {
    for (String name :
        Arrays.asList(
            "251206_M00146_0001_X",
            "20251202_LH00224_0300_A22",
            "251001_M00146_0000_Y",
            "notADate_run",
            "251399_M00146_0002_Z", // six digits, but not a real date
            "251206_A00469_0616_AHQQQ",
            "Instrument")) {
      root.newFolder(name);
    }

    assertEquals(
        Arrays.asList(
            // unparseable names are treated as oldest, ordered by name
            "251399_M00146_0002_Z",
            "notADate_run",
            "251001_M00146_0000_Y",
            "20251202_LH00224_0300_A22",
            // same date: ordered by name
            "251206_A00469_0616_AHQQQ",
            "251206_M00146_0001_X"),
        instance.getRunsFromRoot(root.getRoot()).map(File::getName).collect(Collectors.toList()));
  }

  /**
   * The value of runscanner_no_readable_runs_in_root for a root, or null if it has not been set.
   */
  public static Double noRunsInRoot(File root) {
    for (MetricSnapshot snapshot : PrometheusRegistry.defaultRegistry.scrape()) {
      if (snapshot.getMetadata().getName().equals("runscanner_no_readable_runs_in_root")) {
        for (GaugeDataPointSnapshot point : ((GaugeSnapshot) snapshot).getDataPoints()) {
          if (root.getPath().equals(point.getLabels().get("root"))) {
            return point.getValue();
          }
        }
      }
    }
    return null;
  }

  @Test
  public void testGetRunsFromRootTreatsUnlistableRootAsEmptyAndReportsIt() throws IOException {
    // listFiles returns null for a path that does not exist, as it does for an I/O error
    File missing = new File(root.getRoot(), "notYetMounted");

    assertEquals(0, instance.getRunsFromRoot(missing).count());
    assertEquals(Double.valueOf(1), noRunsInRoot(missing));

    // once the root can be listed again, the metric clears
    root.newFolder("notYetMounted", "251206_M00146_0001_X");
    assertEquals(1, instance.getRunsFromRoot(missing).count());
    assertEquals(Double.valueOf(0), noRunsInRoot(missing));
  }

  @Override
  protected NotificationDto process(File directory) throws IOException {
    return instance.process(directory, TimeZone.getTimeZone("America/Toronto"));
  }

  @Override
  public void testGoldens() throws IOException {
    if (!System.getProperty("skipIllumina", "true").equals("true")) {
      checkDirectory("/illumina");
    }
  }
}
