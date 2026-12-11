package ca.on.oicr.gsi.runscanner.rs.dto.test.ultima;

import ca.on.oicr.gsi.runscanner.dto.AnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.type.PipelineStatus;
import ca.on.oicr.gsi.runscanner.dto.type.WorkflowRunStatus;
import ca.on.oicr.gsi.runscanner.dto.ultima.CramAnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.ultima.MetadataAnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaAnalysisFile;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaAnalysisUnit;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaPipelineRun;
import ca.on.oicr.gsi.runscanner.dto.ultima.UltimaWorkflowRun;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.Assert;
import org.junit.Test;

public class JacksonTest {
  private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

  @Test
  public void testCramAnalysisFileSerializeDeserialize() throws Exception {
    AnalysisFile file = makeCramFile();
    String serialized = mapper.writeValueAsString(file);
    // Deserialize via the base type to exercise the "format" discriminator
    AnalysisFile deserialized = mapper.readerFor(UltimaAnalysisFile.class).readValue(serialized);
    Assert.assertTrue(deserialized instanceof CramAnalysisFile);
    assertAnalysisFileEqual(file, deserialized);
    Assert.assertEquals(Long.valueOf(1111L), ((CramAnalysisFile) deserialized).getReadCount());
    Assert.assertEquals(file, deserialized);
  }

  @Test
  public void testChecksumFieldName() throws Exception {
    JsonNode node = mapper.valueToTree(makeCramFile());
    Assert.assertEquals("AAAAAA==", node.get("crc32cBase64Checksum").asText());
    Assert.assertFalse(node.has("crc32Checksum"));
  }

  @Test
  public void testWorkflowRunSoftwareFieldName() throws Exception {
    JsonNode node = mapper.valueToTree(makeUltimaWorkflowRun());
    Assert.assertEquals("TestRecipe_1.0", node.get("software").get("analysisRecipe").asText());
    Assert.assertTrue(node.get("software").get("photometryVersion").isNull());
    // Ultima reports software through the software map only
    Assert.assertFalse(node.has("softwareVersion"));
  }

  @Test
  public void testMetadataAnalysisFileSerializeDeserialize() throws Exception {
    AnalysisFile file = makeMetadataFile();
    String serialized = mapper.writeValueAsString(file);
    AnalysisFile deserialized = mapper.readerFor(UltimaAnalysisFile.class).readValue(serialized);
    Assert.assertTrue(deserialized instanceof MetadataAnalysisFile);
    assertAnalysisFileEqual(file, deserialized);
  }

  @Test
  public void testUltimaAnalysisUnitSerializeDeserialize() throws Exception {
    UltimaAnalysisUnit unit = makeAnalysisUnit();
    String serialized = mapper.writeValueAsString(unit);
    UltimaAnalysisUnit deserialized =
        mapper.readerFor(UltimaAnalysisUnit.class).readValue(serialized);
    assertAnalysisUnitEqual(unit, deserialized);
  }

  @Test
  public void testUltimaWorkflowRunSerializeDeserialize() throws Exception {
    UltimaWorkflowRun workflowRun = makeUltimaWorkflowRun();
    String serialized = mapper.writeValueAsString(workflowRun);
    // Deserialize via the base type to exercise the "suite" discriminator
    UltimaWorkflowRun deserialized =
        mapper.readerFor(UltimaWorkflowRun.class).readValue(serialized);
    assertWorkflowRunEqual(workflowRun, deserialized);
  }

  @Test
  public void testUltimaPipelineRunSerializeDeserialize() throws Exception {
    UltimaPipelineRun pipelineRun = makeUltimaPipelineRun();
    String serialized = mapper.writeValueAsString(pipelineRun);
    // Deserialize via the base type to exercise the "suite" discriminator
    UltimaPipelineRun deserialized =
        mapper.readerFor(UltimaPipelineRun.class).readValue(serialized);
    assertPipelineRunEqual(pipelineRun, deserialized);
  }

  private CramAnalysisFile makeCramFile() {
    CramAnalysisFile file = new CramAnalysisFile();
    file.setReadCount(1111L);
    file.setPath(URI.create("file:///test-bucket/run/barcode/sample.cram"));
    file.setCrc32cBase64Checksum("AAAAAA==");
    file.setSize(1000L);
    file.setCreatedTime(Instant.EPOCH);
    file.setModifiedTime(Instant.EPOCH);
    return file;
  }

  private MetadataAnalysisFile makeMetadataFile() {
    MetadataAnalysisFile file = new MetadataAnalysisFile();
    file.setPath(URI.create("file:///test-bucket/run/barcode/sample.csv"));
    file.setCrc32cBase64Checksum("BBBBBB==");
    file.setSize(100L);
    file.setCreatedTime(Instant.EPOCH);
    file.setModifiedTime(Instant.EPOCH);
    return file;
  }

  private UltimaAnalysisUnit makeAnalysisUnit() {
    UltimaAnalysisUnit unit = new UltimaAnalysisUnit();
    unit.setBarcode("BC001");
    unit.setLibrary("lib1-lib2");
    unit.setFiles(List.of(makeCramFile(), makeMetadataFile()));
    return unit;
  }

  private UltimaWorkflowRun makeUltimaWorkflowRun() {
    UltimaWorkflowRun workflowRun = new UltimaWorkflowRun("CRAMGeneration");
    workflowRun.setStartTime(Instant.MIN);
    Map<String, String> software = new TreeMap<>();
    software.put("analysisRecipe", "TestRecipe_1.0");
    software.put("pegasusVersion", "1.2.3");
    software.put("photometryVersion", null);
    workflowRun.setSoftware(software);
    workflowRun.complete();
    workflowRun.setAnalysisOutputs(List.of(makeAnalysisUnit()));
    return workflowRun;
  }

  private UltimaPipelineRun makeUltimaPipelineRun() {
    UltimaPipelineRun pipelineRun = new UltimaPipelineRun(1);
    pipelineRun.setPipelineStatus(PipelineStatus.COMPLETE);
    pipelineRun.put(makeUltimaWorkflowRun());
    return pipelineRun;
  }

  private static void assertAnalysisFileEqual(AnalysisFile one, AnalysisFile two) {
    Assert.assertEquals(one.getFormatType(), two.getFormatType());
    Assert.assertEquals(one.getPath(), two.getPath());
    // Format-specific fields (e.g. the checksum) are covered by each subclass's equals
    Assert.assertEquals(one, two);
    Assert.assertEquals(one.getSize(), two.getSize());
    Assert.assertEquals(one.getCreatedTime(), two.getCreatedTime());
    Assert.assertEquals(one.getModifiedTime(), two.getModifiedTime());
  }

  private static void assertAnalysisUnitEqual(UltimaAnalysisUnit one, UltimaAnalysisUnit two) {
    Assert.assertEquals(one.getBarcode(), two.getBarcode());
    Assert.assertEquals(one.getLibrary(), two.getLibrary());
    Assert.assertEquals(one.getFiles().size(), two.getFiles().size());
    assertAnalysisFileEqual(one.getFiles().get(0), two.getFiles().get(0));
    assertAnalysisFileEqual(one.getFiles().get(1), two.getFiles().get(1));
  }

  private static void assertWorkflowRunEqual(UltimaWorkflowRun one, UltimaWorkflowRun two) {
    Assert.assertEquals(one.getWorkflowName(), two.getWorkflowName());
    Assert.assertEquals(WorkflowRunStatus.COMPLETE, two.getWorkflowRunStatus());
    Assert.assertEquals(one.getStartTime(), two.getStartTime());
    Assert.assertEquals(one.getSoftware(), two.getSoftware());
    Assert.assertTrue(two.getSoftware().containsKey("photometryVersion"));
    Assert.assertEquals(one.getAnalysisOutputs().size(), two.getAnalysisOutputs().size());
    assertAnalysisUnitEqual(one.getAnalysisOutputs().get(0), two.getAnalysisOutputs().get(0));
  }

  private static void assertPipelineRunEqual(UltimaPipelineRun one, UltimaPipelineRun two) {
    Assert.assertEquals(one.getAttempt(), two.getAttempt());
    Assert.assertEquals(one.getPipelineStatus(), two.getPipelineStatus());
    assertWorkflowRunEqual(one.getWorkflowRuns().get(0), two.getWorkflowRuns().get(0));
  }
}
