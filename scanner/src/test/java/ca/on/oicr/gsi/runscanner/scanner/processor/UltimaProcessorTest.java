package ca.on.oicr.gsi.runscanner.scanner.processor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.on.oicr.gsi.runscanner.dto.NotificationDto;
import ca.on.oicr.gsi.runscanner.dto.PipelineRun;
import ca.on.oicr.gsi.runscanner.dto.UltimaNotificationDto;
import ca.on.oicr.gsi.runscanner.dto.type.PipelineStatus;
import ca.on.oicr.gsi.runscanner.dto.type.Platform;
import ca.on.oicr.gsi.runscanner.dto.type.WorkflowRunStatus;
import ca.on.oicr.gsi.runscanner.dto.ultima.CramAnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.ultima.MetadataAnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaAnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaAnalysisUnit;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaPipelineRun;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaWorkflowRun;
import ca.on.oicr.gsi.runscanner.scanner.processor.RunProcessor.Builder;
import ca.on.oicr.gsi.runscanner.scanner.processor.ultima.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.zip.CRC32C;
import org.apache.commons.io.FileUtils;
import org.junit.Test;

public class UltimaProcessorTest extends AbstractProcessorTest {

  private static final ObjectMapper mapper = new ObjectMapper();

  /** An abbreviated CRAM stats CSV, in the same format Ultima writes beside each CRAM. */
  private static final String CRAM_STATS_CSV =
      "PF_Barcode_reads,1111\nPCT_PF_aligned,0\nPCT_PF_Q20_bases,90.44\nMean_quality,33.17\n";

  public UltimaProcessorTest() {
    super(UltimaNotificationDto.class);
  }

  @Override
  protected NotificationDto process(File directory) throws IOException {

    // Load the mock JSONs data from the test directory
    File mockRunsummaryFile = new File(directory, "ultima-api-runsummary-response.json");
    JsonNode mockRunsummaryJson = mapper.readTree(mockRunsummaryFile);
    File mockSampleDBFile = new File(directory, "sampledb-api-response.json");
    JsonNode mockSampleDBJson = mapper.readTree(mockSampleDBFile);
    File mockTTMetricsFile = new File(directory, "ultima-api-TT-metric-response.json");
    JsonNode mockTTMetricsJson = mapper.readTree(mockTTMetricsFile);

    String runId = mockRunsummaryJson.path("runid").asText("");
    String samplePlate = mockRunsummaryJson.path("AMP_SamplePlate").asText("");

    UltimaApiClient mockClient = mock(UltimaApiClient.class);
    when(mockClient.fetchAllRunSummaries())
        .thenReturn(Collections.singletonList(mockRunsummaryJson));
    when(mockClient.fetchSampleDB(samplePlate)).thenReturn(mockSampleDBJson);
    when(mockClient.fetchBarcodeMetrics(runId, "TT")).thenReturn(mockTTMetricsJson);

    UltimaStorageClient mockStorageClient = mock(UltimaStorageClient.class);
    when(mockStorageClient.ls(any())).thenReturn(Collections.emptyList());

    // Create the processor with the Mock clients instead of the real ones
    DefaultUltima processor =
        new DefaultUltima(
            new Builder(Platform.ULTIMA, "unittest", null), mockClient, mockStorageClient);

    // Manually populate the cache to avoid a "missing from cache" error
    processor.getRunsFromRoot(directory.getParentFile()).count();

    return processor.process(directory, TimeZone.getTimeZone("America/Toronto"));
  }

  /**
   * Verifies that GCS bucket contents (run folder, barcode folders, and files) are correctly mapped
   * into UltimaWorkflowRun/UltimaAnalysisUnit/AnalysisFile structures on the DTO.
   */
  @Test
  public void testWorkflowRuns() throws IOException {
    File directory = new File(this.getClass().getResource("/ultima/123456").getPath());

    // Load mock API responses
    File mockRunsummaryFile = new File(directory, "ultima-api-runsummary-response.json");
    JsonNode mockRunsummaryJson = mapper.readTree(mockRunsummaryFile);
    File mockSampleDBFile = new File(directory, "sampledb-api-response.json");
    JsonNode mockSampleDBJson = mapper.readTree(mockSampleDBFile);
    File mockTTMetricsFile = new File(directory, "ultima-api-TT-metric-response.json");
    JsonNode mockTTMetricsJson = mapper.readTree(mockTTMetricsFile);

    String runId = mockRunsummaryJson.path("runid").asText("");
    String samplePlate = mockRunsummaryJson.path("AMP_SamplePlate").asText("");

    UltimaApiClient mockClient = mock(UltimaApiClient.class);
    when(mockClient.fetchAllRunSummaries())
        .thenReturn(Collections.singletonList(mockRunsummaryJson));
    when(mockClient.fetchSampleDB(samplePlate)).thenReturn(mockSampleDBJson);
    when(mockClient.fetchBarcodeMetrics(runId, "TT")).thenReturn(mockTTMetricsJson);

    // GCS path layout under test:
    // Sequencer root → run folder: {runId}-{YYYYMMDD}_{suffix}/
    //   Run folder → barcode folder: {runId}-{library}-{barcode}/
    //     Barcode folder → files: sample.cram, sample.csv
    String bucket = "test-bucket";
    String runFolderName = "123456-20240507_1234";
    String runFolderFullPath = bucket + "/" + runFolderName + "/";
    String barcodeFolderName = "123456-lib1-lib2-TT";
    String barcodeFolderFullPath = runFolderFullPath + barcodeFolderName + "/";
    String cramFileName = barcodeFolderName + ".cram";
    String metaFileName = barcodeFolderName + ".csv";

    // Fixed timestamp used for all GCS blob create/update times
    OffsetDateTime fixedTime = OffsetDateTime.of(2024, 5, 7, 10, 0, 0, 0, ZoneOffset.UTC);

    // Run folder entry returned when listing the sequencer root directory
    UltimaStorageEntry runFolderEntry = mock(UltimaStorageEntry.class);
    when(runFolderEntry.isDirectory()).thenReturn(true);
    when(runFolderEntry.getName()).thenReturn(runFolderName);
    when(runFolderEntry.getFullPath()).thenReturn(runFolderFullPath);

    UltimaStorageEntry cramEntry = mock(UltimaStorageEntry.class);
    when(cramEntry.isDirectory()).thenReturn(false);
    when(cramEntry.getName()).thenReturn(cramFileName);
    when(cramEntry.getFullPath()).thenReturn(barcodeFolderFullPath + cramFileName);
    when(cramEntry.getPath())
        .thenReturn(URI.create("gs://" + barcodeFolderFullPath + cramFileName));
    when(cramEntry.getCrc32cBase64Checksum()).thenReturn("AAAAAA==");
    when(cramEntry.getSize()).thenReturn(1000L);
    when(cramEntry.getCreatedTime()).thenReturn(fixedTime.toInstant());
    when(cramEntry.getModifiedTime()).thenReturn(fixedTime.toInstant());

    // CRAM stats file entry, holding the read count for the CRAM
    UltimaStorageEntry metaEntry = mock(UltimaStorageEntry.class);
    when(metaEntry.isDirectory()).thenReturn(false);
    when(metaEntry.getName()).thenReturn(metaFileName);
    when(metaEntry.getFullPath()).thenReturn(barcodeFolderFullPath + metaFileName);
    when(metaEntry.getPath())
        .thenReturn(URI.create("gs://" + barcodeFolderFullPath + metaFileName));
    when(metaEntry.getCrc32cBase64Checksum()).thenReturn("AAAAAA==");
    when(metaEntry.getSize()).thenReturn(100L);
    when(metaEntry.getCreatedTime()).thenReturn(fixedTime.toInstant());
    when(metaEntry.getModifiedTime()).thenReturn(fixedTime.toInstant());

    UltimaStorageClient mockStorageClient = mock(UltimaStorageClient.class);
    when(mockStorageClient.ls(any())).thenReturn(Collections.emptyList());
    // Listing the sequencer root (local test resource path) returns the run folder
    when(mockStorageClient.ls(directory.getParentFile().getPath()))
        .thenReturn(List.of(runFolderEntry));
    // Recursively listing the run folder returns the barcode folder and its files
    UltimaStorageEntry barcodeFolderEntry =
        mockFolderEntry(barcodeFolderFullPath, barcodeFolderName);
    when(mockStorageClient.lsRecursive(runFolderFullPath))
        .thenReturn(List.of(barcodeFolderEntry, cramEntry, metaEntry));
    when(mockStorageClient.readFile(barcodeFolderFullPath + metaFileName))
        .thenReturn(CRAM_STATS_CSV);

    DefaultUltima processor =
        new DefaultUltima(
            new Builder(Platform.ULTIMA, "unittest", null), mockClient, mockStorageClient);
    processor.getRunsFromRoot(directory.getParentFile()).count();
    UltimaNotificationDto result =
        (UltimaNotificationDto)
            processor.process(directory, TimeZone.getTimeZone("America/Toronto"));

    // One pipeline run per run folder
    List<PipelineRun> pipelineRuns = result.getPipelineRuns();
    assertEquals(1, pipelineRuns.size());

    UltimaPipelineRun pipelineRun = (UltimaPipelineRun) pipelineRuns.get(0);
    assertEquals(1, pipelineRun.getAttempt());
    assertEquals(PipelineStatus.COMPLETE, pipelineRun.getPipelineStatus());

    // One workflow run per pipeline run
    List<UltimaWorkflowRun> workflowRuns = pipelineRun.getWorkflowRuns();
    assertEquals(1, workflowRuns.size());

    UltimaWorkflowRun workflowRun = workflowRuns.get(0);
    assertEquals("CRAMGeneration", workflowRun.getWorkflowName());
    assertEquals(WorkflowRunStatus.COMPLETE, workflowRun.getWorkflowRunStatus());
    assertExpectedSoftware(workflowRun);
    // "Eastern Standard Time" is not a valid Java timezone ID so TimeZone.getTimeZone() falls back
    // to UTC, meaning the parsed Analysis_Start_Time is interpreted as-is in UTC.
    assertEquals(Instant.parse("2024-05-07T12:00:00Z"), workflowRun.getStartTime());

    // One analysis unit per barcode folder
    List<UltimaAnalysisUnit> units = workflowRun.getAnalysisOutputs();
    assertEquals(1, units.size());

    UltimaAnalysisUnit unit = units.get(0);
    assertEquals("TT", unit.getBarcode());
    assertEquals("lib1-lib2", unit.getLibrary());

    // Only the CRAM file is included; the metadata file has no consumer yet and is excluded.
    List<UltimaAnalysisFile> files = unit.getFiles();
    assertEquals(1, files.size());

    CramAnalysisFile cramFile = (CramAnalysisFile) files.get(0);
    assertEquals(URI.create("gs://" + barcodeFolderFullPath + cramFileName), cramFile.getPath());
    assertEquals("AAAAAA==", cramFile.getCrc32cBase64Checksum());
    assertEquals(1000L, cramFile.getSize());
    assertEquals(fixedTime.toInstant(), cramFile.getCreatedTime());
    assertEquals(fixedTime.toInstant(), cramFile.getModifiedTime());
    assertEquals(Long.valueOf(1111L), cramFile.getReadCount());

    // The run folder is listed once, recursively, rather than once per barcode folder
    verify(mockStorageClient).lsRecursive(runFolderFullPath);
    verify(mockStorageClient, never()).ls(runFolderFullPath);
    verify(mockStorageClient, never()).ls(barcodeFolderFullPath);
  }

  /**
   * Verifies that a CRAM with no stats CSV has no read count, but does not hold the CRAMGeneration
   * workflow run (or the pipeline run) back from completing once the upload is complete.
   */
  @Test
  public void testMissingCramStatsCsv() throws IOException {
    UltimaStorageClient mockStorageClient = mock(UltimaStorageClient.class);
    UltimaPipelineRun pipelineRun = processSingleCramRun(mockStorageClient, "0220", false);

    assertEquals(PipelineStatus.COMPLETE, pipelineRun.getPipelineStatus());
    UltimaWorkflowRun workflowRun = pipelineRun.get("CRAMGeneration");
    assertEquals(WorkflowRunStatus.COMPLETE, workflowRun.getWorkflowRunStatus());
    CramAnalysisFile cramFile =
        (CramAnalysisFile) workflowRun.getAnalysisOutputs().get(0).getFiles().get(0);
    assertNull(cramFile.getReadCount());
  }

  /**
   * Verifies that CRAM stats CSVs are not read until the Nexus API reports the upload as complete,
   * so read counts stay null while the upload is in progress.
   */
  @Test
  public void testCramStatsNotReadBeforeUploadComplete() throws IOException {
    UltimaStorageClient mockStorageClient = mock(UltimaStorageClient.class);
    when(mockStorageClient.readFile(any())).thenReturn(CRAM_STATS_CSV);
    // Analysis complete, upload in progress
    UltimaPipelineRun pipelineRun = processSingleCramRun(mockStorageClient, "0210", true);

    verify(mockStorageClient, never()).readFile(any());
    assertEquals(PipelineStatus.INCOMPLETE, pipelineRun.getPipelineStatus());
    UltimaWorkflowRun workflowRun = pipelineRun.get("CRAMGeneration");
    assertEquals(WorkflowRunStatus.PENDING, workflowRun.getWorkflowRunStatus());
    CramAnalysisFile cramFile =
        (CramAnalysisFile) workflowRun.getAnalysisOutputs().get(0).getFiles().get(0);
    assertNull(cramFile.getReadCount());
  }

  /**
   * Processes the test run with a single barcode folder containing one CRAM, and optionally its
   * stats CSV.
   *
   * @param mockStorageClient a mock storage client; its directory listings are set up here
   * @param analysisStatus the Nexus "analysisstatus" value to use for the run
   */
  private UltimaPipelineRun processSingleCramRun(
      UltimaStorageClient mockStorageClient, String analysisStatus, boolean includeStatsCsv)
      throws IOException {
    File directory = new File(this.getClass().getResource("/ultima/123456").getPath());

    ObjectNode mockRunsummaryJson =
        (ObjectNode) mapper.readTree(new File(directory, "ultima-api-runsummary-response.json"));
    mockRunsummaryJson.put("analysisstatus", analysisStatus);
    JsonNode mockSampleDBJson = mapper.readTree(new File(directory, "sampledb-api-response.json"));
    JsonNode mockTTMetricsJson =
        mapper.readTree(new File(directory, "ultima-api-TT-metric-response.json"));
    String runId = mockRunsummaryJson.path("runid").asText("");
    String samplePlate = mockRunsummaryJson.path("AMP_SamplePlate").asText("");

    UltimaApiClient mockClient = mock(UltimaApiClient.class);
    when(mockClient.fetchAllRunSummaries())
        .thenReturn(Collections.singletonList(mockRunsummaryJson));
    when(mockClient.fetchSampleDB(samplePlate)).thenReturn(mockSampleDBJson);
    when(mockClient.fetchBarcodeMetrics(runId, "TT")).thenReturn(mockTTMetricsJson);

    String runFolderName = "123456-20240507_1234";
    String runFolderFullPath = "test-bucket/" + runFolderName + "/";
    String barcodeFolderName = "123456-lib1-lib2-TT";
    String barcodeFolderFullPath = runFolderFullPath + barcodeFolderName + "/";
    String cramFileName = barcodeFolderName + ".cram";

    UltimaStorageEntry runFolderEntry = mock(UltimaStorageEntry.class);
    when(runFolderEntry.isDirectory()).thenReturn(true);
    when(runFolderEntry.getName()).thenReturn(runFolderName);
    when(runFolderEntry.getFullPath()).thenReturn(runFolderFullPath);

    UltimaStorageEntry cramEntry = mock(UltimaStorageEntry.class);
    when(cramEntry.isDirectory()).thenReturn(false);
    when(cramEntry.getName()).thenReturn(cramFileName);
    when(cramEntry.getFullPath()).thenReturn(barcodeFolderFullPath + cramFileName);
    when(cramEntry.getPath())
        .thenReturn(URI.create("gs://" + barcodeFolderFullPath + cramFileName));

    UltimaStorageEntry barcodeFolderEntry =
        mockFolderEntry(barcodeFolderFullPath, barcodeFolderName);
    List<UltimaStorageEntry> barcodeFolderContents =
        includeStatsCsv
            ? List.of(
                barcodeFolderEntry,
                cramEntry,
                mockStatsEntry(barcodeFolderFullPath, barcodeFolderName + ".csv"))
            : List.of(barcodeFolderEntry, cramEntry);

    when(mockStorageClient.ls(any())).thenReturn(Collections.emptyList());
    when(mockStorageClient.ls(directory.getParentFile().getPath()))
        .thenReturn(List.of(runFolderEntry));
    when(mockStorageClient.lsRecursive(runFolderFullPath)).thenReturn(barcodeFolderContents);

    DefaultUltima processor =
        new DefaultUltima(
            new Builder(Platform.ULTIMA, "unittest", null), mockClient, mockStorageClient);
    processor.getRunsFromRoot(directory.getParentFile()).count();
    UltimaNotificationDto result =
        (UltimaNotificationDto)
            processor.process(directory, TimeZone.getTimeZone("America/Toronto"));
    return (UltimaPipelineRun) result.getPipelineRuns().get(0);
  }

  /**
   * Verifies that a barcode folder containing a "_mergeContext.csv" file (in addition to the CRAM
   * file) produces a second "EmSeq" workflow run, alongside the unchanged "CRAMGeneration" one,
   * while a barcode folder with only a CRAM file does not.
   */
  @Test
  public void testEmSeqWorkflowRun() throws IOException {
    File directory = new File(this.getClass().getResource("/ultima/123456").getPath());

    File mockRunsummaryFile = new File(directory, "ultima-api-runsummary-response.json");
    JsonNode mockRunsummaryJson = mapper.readTree(mockRunsummaryFile);
    File mockSampleDBFile = new File(directory, "sampledb-api-response.json");
    JsonNode mockSampleDBJson = mapper.readTree(mockSampleDBFile);
    File mockTTMetricsFile = new File(directory, "ultima-api-TT-metric-response.json");
    JsonNode mockTTMetricsJson = mapper.readTree(mockTTMetricsFile);

    String runId = mockRunsummaryJson.path("runid").asText("");
    String samplePlate = mockRunsummaryJson.path("AMP_SamplePlate").asText("");

    UltimaApiClient mockClient = mock(UltimaApiClient.class);
    when(mockClient.fetchAllRunSummaries())
        .thenReturn(Collections.singletonList(mockRunsummaryJson));
    when(mockClient.fetchSampleDB(samplePlate)).thenReturn(mockSampleDBJson);
    when(mockClient.fetchBarcodeMetrics(runId, "TT")).thenReturn(mockTTMetricsJson);

    String bucket = "test-bucket";
    String runFolderName = "123456-20240507_1234";
    String runFolderFullPath = bucket + "/" + runFolderName + "/";

    // Barcode folder with both a CRAM file and a _mergeContext.csv file: expect an EmSeq unit.
    String emSeqBarcodeFolderName = "123456-lib1-lib2-TT";
    String emSeqBarcodeFolderFullPath = runFolderFullPath + emSeqBarcodeFolderName + "/";
    String cramFileName = emSeqBarcodeFolderName + ".cram";
    String mergeContextFileName = emSeqBarcodeFolderName + "_mergeContext.csv";

    // Barcode folder with only a CRAM file: expect no EmSeq unit for it.
    String cramOnlyBarcodeFolderName = "123456-lib3-lib4-AA";
    String cramOnlyBarcodeFolderFullPath = runFolderFullPath + cramOnlyBarcodeFolderName + "/";
    String cramOnlyFileName = cramOnlyBarcodeFolderName + ".cram";

    OffsetDateTime fixedTime = OffsetDateTime.of(2024, 5, 7, 10, 0, 0, 0, ZoneOffset.UTC);

    UltimaStorageEntry runFolderEntry = mock(UltimaStorageEntry.class);
    when(runFolderEntry.isDirectory()).thenReturn(true);
    when(runFolderEntry.getName()).thenReturn(runFolderName);
    when(runFolderEntry.getFullPath()).thenReturn(runFolderFullPath);

    UltimaStorageEntry cramEntry = mock(UltimaStorageEntry.class);
    when(cramEntry.isDirectory()).thenReturn(false);
    when(cramEntry.getName()).thenReturn(cramFileName);
    when(cramEntry.getFullPath()).thenReturn(emSeqBarcodeFolderFullPath + cramFileName);
    when(cramEntry.getPath())
        .thenReturn(URI.create("gs://" + emSeqBarcodeFolderFullPath + cramFileName));
    when(cramEntry.getCrc32cBase64Checksum()).thenReturn("AAAAAA==");
    when(cramEntry.getSize()).thenReturn(1000L);
    when(cramEntry.getCreatedTime()).thenReturn(fixedTime.toInstant());
    when(cramEntry.getModifiedTime()).thenReturn(fixedTime.toInstant());

    UltimaStorageEntry mergeContextEntry = mock(UltimaStorageEntry.class);
    when(mergeContextEntry.isDirectory()).thenReturn(false);
    when(mergeContextEntry.getName()).thenReturn(mergeContextFileName);
    when(mergeContextEntry.getFullPath())
        .thenReturn(emSeqBarcodeFolderFullPath + mergeContextFileName);
    when(mergeContextEntry.getPath())
        .thenReturn(URI.create("gs://" + emSeqBarcodeFolderFullPath + mergeContextFileName));
    when(mergeContextEntry.getCrc32cBase64Checksum()).thenReturn("BBBBBB==");
    when(mergeContextEntry.getSize()).thenReturn(200L);
    when(mergeContextEntry.getCreatedTime()).thenReturn(fixedTime.toInstant());
    when(mergeContextEntry.getModifiedTime()).thenReturn(fixedTime.toInstant());

    UltimaStorageEntry cramOnlyEntry = mock(UltimaStorageEntry.class);
    when(cramOnlyEntry.isDirectory()).thenReturn(false);
    when(cramOnlyEntry.getName()).thenReturn(cramOnlyFileName);
    when(cramOnlyEntry.getFullPath()).thenReturn(cramOnlyBarcodeFolderFullPath + cramOnlyFileName);
    when(cramOnlyEntry.getPath())
        .thenReturn(URI.create("gs://" + cramOnlyBarcodeFolderFullPath + cramOnlyFileName));
    when(cramOnlyEntry.getCrc32cBase64Checksum()).thenReturn("CCCCCC==");
    when(cramOnlyEntry.getSize()).thenReturn(1500L);
    when(cramOnlyEntry.getCreatedTime()).thenReturn(fixedTime.toInstant());
    when(cramOnlyEntry.getModifiedTime()).thenReturn(fixedTime.toInstant());

    // Each CRAM has a stats CSV beside it with its read count
    UltimaStorageEntry cramStatsEntry =
        mockStatsEntry(emSeqBarcodeFolderFullPath, emSeqBarcodeFolderName + ".csv");
    UltimaStorageEntry cramOnlyStatsEntry =
        mockStatsEntry(cramOnlyBarcodeFolderFullPath, cramOnlyBarcodeFolderName + ".csv");

    UltimaStorageClient mockStorageClient = mock(UltimaStorageClient.class);
    when(mockStorageClient.ls(any())).thenReturn(Collections.emptyList());
    when(mockStorageClient.readFile(any())).thenReturn(CRAM_STATS_CSV);
    when(mockStorageClient.ls(directory.getParentFile().getPath()))
        .thenReturn(List.of(runFolderEntry));
    // Recursive listing of both barcode folders and their files
    UltimaStorageEntry emSeqFolderEntry =
        mockFolderEntry(emSeqBarcodeFolderFullPath, emSeqBarcodeFolderName);
    UltimaStorageEntry cramOnlyFolderEntry =
        mockFolderEntry(cramOnlyBarcodeFolderFullPath, cramOnlyBarcodeFolderName);
    when(mockStorageClient.lsRecursive(runFolderFullPath))
        .thenReturn(
            List.of(
                emSeqFolderEntry,
                cramEntry,
                cramStatsEntry,
                mergeContextEntry,
                cramOnlyFolderEntry,
                cramOnlyEntry,
                cramOnlyStatsEntry));

    DefaultUltima processor =
        new DefaultUltima(
            new Builder(Platform.ULTIMA, "unittest", null), mockClient, mockStorageClient);
    processor.getRunsFromRoot(directory.getParentFile()).count();
    UltimaNotificationDto result =
        (UltimaNotificationDto)
            processor.process(directory, TimeZone.getTimeZone("America/Toronto"));

    List<PipelineRun> pipelineRuns = result.getPipelineRuns();
    assertEquals(1, pipelineRuns.size());
    UltimaPipelineRun pipelineRun = (UltimaPipelineRun) pipelineRuns.get(0);
    assertEquals(PipelineStatus.COMPLETE, pipelineRun.getPipelineStatus());

    // Both CRAMGeneration (unchanged) and the new EmSeq workflow run are present.
    List<UltimaWorkflowRun> workflowRuns = pipelineRun.getWorkflowRuns();
    assertEquals(2, workflowRuns.size());

    UltimaWorkflowRun cramWorkflowRun = pipelineRun.get("CRAMGeneration");
    assertNotNull(cramWorkflowRun);
    assertEquals(WorkflowRunStatus.COMPLETE, cramWorkflowRun.getWorkflowRunStatus());
    // One CRAM analysis unit per barcode folder, regardless of EM-seq output, in listing order
    List<UltimaAnalysisUnit> cramUnits = cramWorkflowRun.getAnalysisOutputs();
    assertEquals(2, cramUnits.size());
    assertEquals("TT", cramUnits.get(0).getBarcode());
    assertEquals(
        URI.create("gs://" + emSeqBarcodeFolderFullPath + cramFileName),
        cramUnits.get(0).getFiles().get(0).getPath());
    assertEquals("AA", cramUnits.get(1).getBarcode());
    assertEquals(
        URI.create("gs://" + cramOnlyBarcodeFolderFullPath + cramOnlyFileName),
        cramUnits.get(1).getFiles().get(0).getPath());

    UltimaWorkflowRun emSeqWorkflowRun = pipelineRun.get("EmSeq");
    assertNotNull(emSeqWorkflowRun);
    assertEquals(WorkflowRunStatus.COMPLETE, emSeqWorkflowRun.getWorkflowRunStatus());
    assertExpectedSoftware(emSeqWorkflowRun);
    assertEquals(Instant.parse("2024-05-07T12:00:00Z"), emSeqWorkflowRun.getStartTime());

    // Only the barcode folder with a _mergeContext.csv file gets an EmSeq analysis unit.
    List<UltimaAnalysisUnit> emSeqUnits = emSeqWorkflowRun.getAnalysisOutputs();
    assertEquals(1, emSeqUnits.size());

    UltimaAnalysisUnit emSeqUnit = emSeqUnits.get(0);
    assertEquals("TT", emSeqUnit.getBarcode());
    assertEquals("lib1-lib2", emSeqUnit.getLibrary());

    List<UltimaAnalysisFile> emSeqFiles = emSeqUnit.getFiles();
    assertEquals(1, emSeqFiles.size());

    MetadataAnalysisFile mergeContextFile = (MetadataAnalysisFile) emSeqFiles.get(0);
    assertEquals(
        URI.create("gs://" + emSeqBarcodeFolderFullPath + mergeContextFileName),
        mergeContextFile.getPath());
    assertEquals("BBBBBB==", mergeContextFile.getCrc32cBase64Checksum());
    assertEquals(200L, mergeContextFile.getSize());
    assertEquals(fixedTime.toInstant(), mergeContextFile.getCreatedTime());
    assertEquals(fixedTime.toInstant(), mergeContextFile.getModifiedTime());
  }

  private static UltimaStorageEntry mockFolderEntry(String folderFullPath, String folderName) {
    UltimaStorageEntry entry = mock(UltimaStorageEntry.class);
    when(entry.isDirectory()).thenReturn(true);
    when(entry.getName()).thenReturn(folderName);
    when(entry.getFullPath()).thenReturn(folderFullPath);
    return entry;
  }

  private static UltimaStorageEntry mockStatsEntry(String folderFullPath, String fileName) {
    UltimaStorageEntry entry = mock(UltimaStorageEntry.class);
    when(entry.isDirectory()).thenReturn(false);
    when(entry.getName()).thenReturn(fileName);
    when(entry.getFullPath()).thenReturn(folderFullPath + fileName);
    when(entry.getPath()).thenReturn(URI.create("gs://" + folderFullPath + fileName));
    return entry;
  }

  /**
   * Verifies that the same run folder/barcode folder/CRAM layout is correctly mapped when served by
   * a real local filesystem directory via {@link LocalStorageClient}, instead of a mocked GCS
   * bucket.
   */
  @Test
  public void testLocalStorageWorkflowRuns() throws IOException {
    File directory = new File(this.getClass().getResource("/ultima/123456").getPath());

    File mockRunsummaryFile = new File(directory, "ultima-api-runsummary-response.json");
    JsonNode mockRunsummaryJson = mapper.readTree(mockRunsummaryFile);
    File mockSampleDBFile = new File(directory, "sampledb-api-response.json");
    JsonNode mockSampleDBJson = mapper.readTree(mockSampleDBFile);
    File mockTTMetricsFile = new File(directory, "ultima-api-TT-metric-response.json");
    JsonNode mockTTMetricsJson = mapper.readTree(mockTTMetricsFile);

    String runId = mockRunsummaryJson.path("runid").asText("");
    String samplePlate = mockRunsummaryJson.path("AMP_SamplePlate").asText("");

    UltimaApiClient mockClient = mock(UltimaApiClient.class);
    when(mockClient.fetchAllRunSummaries())
        .thenReturn(Collections.singletonList(mockRunsummaryJson));
    when(mockClient.fetchSampleDB(samplePlate)).thenReturn(mockSampleDBJson);
    when(mockClient.fetchBarcodeMetrics(runId, "TT")).thenReturn(mockTTMetricsJson);

    // Local path layout under test, mirroring testWorkflowRuns():
    // sequencerRoot -> run folder -> barcode folder -> files
    Path sequencerRoot = Files.createTempDirectory("ultima-local-test");
    try {
      Path runFolder = Files.createDirectory(sequencerRoot.resolve("123456-20240507_1234"));
      Path barcodeFolder = Files.createDirectory(runFolder.resolve("123456-lib1-lib2-TT"));
      Path cramFile = Files.createFile(barcodeFolder.resolve("123456-lib1-lib2-TT.cram"));
      Files.write(cramFile, new byte[1000]);
      Files.writeString(barcodeFolder.resolve("123456-lib1-lib2-TT.csv"), CRAM_STATS_CSV);
      // The run folder is listed recursively: run-level files and files nested below a barcode
      // folder are not part of any barcode's output
      Files.writeString(runFolder.resolve("run-level.cram"), "");
      Path nestedFolder = Files.createDirectory(barcodeFolder.resolve("nested"));
      Files.writeString(nestedFolder.resolve("nested.cram"), "");

      DefaultUltima processor =
          new DefaultUltima(
              new Builder(Platform.ULTIMA, "unittest", null), mockClient, new LocalStorageClient());
      processor.getRunsFromRoot(sequencerRoot.toFile()).count();
      UltimaNotificationDto result =
          (UltimaNotificationDto)
              processor.process(
                  new File(sequencerRoot.toFile(), runId), TimeZone.getTimeZone("America/Toronto"));

      UltimaPipelineRun pipelineRun = (UltimaPipelineRun) result.getPipelineRuns().get(0);
      assertEquals(PipelineStatus.COMPLETE, pipelineRun.getPipelineStatus());

      UltimaWorkflowRun workflowRun = pipelineRun.getWorkflowRuns().get(0);
      List<UltimaAnalysisUnit> units = workflowRun.getAnalysisOutputs();
      assertEquals(1, units.size());

      UltimaAnalysisUnit unit = units.get(0);
      assertEquals("TT", unit.getBarcode());
      assertEquals("lib1-lib2", unit.getLibrary());

      // Only the CRAM file is included; the metadata file has no consumer yet and is excluded.
      List<UltimaAnalysisFile> files = unit.getFiles();
      assertEquals(1, files.size());

      CramAnalysisFile cramAnalysisFile = (CramAnalysisFile) files.get(0);
      assertEquals(cramFile.toAbsolutePath().toUri(), cramAnalysisFile.getPath());
      assertEquals(1000L, cramAnalysisFile.getSize());
      // Local storage computes the CRC32C itself, in the same base64 format GCS reports
      CRC32C expectedCrc32c = new CRC32C();
      expectedCrc32c.update(Files.readAllBytes(cramFile));
      String expectedChecksum =
          Base64.getEncoder()
              .encodeToString(
                  ByteBuffer.allocate(4).putInt((int) expectedCrc32c.getValue()).array());
      assertEquals(expectedChecksum, cramAnalysisFile.getCrc32cBase64Checksum());
      assertNotNull(cramAnalysisFile.getCreatedTime());
      assertNotNull(cramAnalysisFile.getModifiedTime());
      assertEquals(Long.valueOf(1111L), cramAnalysisFile.getReadCount());
    } finally {
      FileUtils.deleteDirectory(sequencerRoot.toFile());
    }
  }

  @Override
  @Test
  public void testGoldens() throws IOException {
    checkDirectory("/ultima");
  }

  private static void assertExpectedSoftware(UltimaWorkflowRun workflowRun) {
    Map<String, String> expected = new TreeMap<>();
    expected.put("sampleDbVersion", "2.3.4");
    expected.put("pegasusVersion", "5.6.7");
    // Present but null in Nexus: kept with a null value
    expected.put("photometryVersion", null);
    expected.put("sequencingRecipe", "UG_116cycles_Baseline_1.8.0.0");
    expected.put("analysisRecipe", "TestAnalysisRecipe");
    expected.put("model", "TestGoldenModel");
    // AnalysisVersion is absent from the Nexus response, so it is not in the map
    assertEquals(expected, workflowRun.getSoftware());
    assertTrue(workflowRun.getSoftware().containsKey("photometryVersion"));
    assertFalse(workflowRun.getSoftware().containsKey("analysisVersion"));
  }
}
