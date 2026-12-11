package ca.on.oicr.gsi.runscanner.dto.ultima;

import ca.on.oicr.gsi.runscanner.dto.WorkflowRun;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public class UltimaWorkflowRun extends WorkflowRun {

  private List<UltimaAnalysisUnit> analysisOutputs = new LinkedList<>();

  private Map<String, String> software = new TreeMap<>();

  public UltimaWorkflowRun(@JsonProperty("workflowName") String workflowName) {
    super(workflowName);
  }

  public List<UltimaAnalysisUnit> getAnalysisOutputs() {
    return analysisOutputs;
  }

  public void setAnalysisOutputs(List<UltimaAnalysisUnit> analysisOutputs) {
    this.analysisOutputs = analysisOutputs;
  }

  public Map<String, String> getSoftware() {
    return software;
  }

  public void setSoftware(Map<String, String> software) {
    this.software = software == null ? new TreeMap<>() : new TreeMap<>(software);
  }

  @Override
  public String toString() {
    return super.toString()
        + ", UltimaWorkflowRun [analysisOutputs="
        + analysisOutputs
        + ", software="
        + software
        + "]";
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) return true;
    if (!super.equals(obj)) return false;
    if (getClass() != obj.getClass()) return false;
    UltimaWorkflowRun other = (UltimaWorkflowRun) obj;
    return Objects.equals(this.analysisOutputs, other.analysisOutputs)
        && Objects.equals(this.software, other.software);
  }

  @Override
  public int hashCode() {
    return Objects.hash(super.hashCode(), analysisOutputs, software);
  }
}
