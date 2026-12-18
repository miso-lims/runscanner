# Unreleased

Changes:
* Ultima workflow runs now have a `software` map that replaces `softwareVersion`
    `softwareVersion` moved from `WorkflowRun` to `DragenWorkflowRun`
    `sampleDbVersion`, `pegasusVersion`, `photometryVersion`, `sequencingRecipe`, `analysisRecipe`, `analysisVersion` and `model` (from `Golden_Model`)
* Add Prometheus counters `runscanner_gcs_ls_requests` and `runscanner_gcs_cat_requests` for the
  total number of Google Cloud Storage list and file read requests (successful and failed)
* Illumina runs are now scheduled to run newest-first, across all instruments
* Fixed issue where an unreadable run folder would fail the whole scan
* Ultima run folders are now listed with a single recursive Google Cloud Storage request per run,
  grouped by barcode folder in Run Scanner, instead of one request per barcode folder

# 2.11.0

Changes:
* Update clang to use version compatible with CI system (not locked version)
* Set CMAKE minimum version to 3.5
  * Add CMAKE flag -ffp-contract=off
* Ultima analysis file checksums are now served as `crc32cBase64Checksum` instead of
    `crc32Checksum`, since they are base64-encoded CRC32C values (as reported by Google Cloud
    Storage), not CRC32.
* Ultima runs using local storage now compute the same base64 CRC32C checksum as Google Cloud
  Storage, rather than a plain CRC32
* Add readCount to Ultima CRAM files, read from PF_Barcode_reads in the stats CSV
  * Stats CSVs are only read once the Nexus API reports the upload as complete. A missing read count
    is left null and does not hold the run back from completing.
* Add Prometheus counter `runscanner_gcs_failed_file_read` for Ultima files in Google Cloud Storage that couldn't be read

# 2.10.0

Changes:
* When new runs are found they're added to the front of the queue
* Add Prometheus metrics for Ultima Google Cloud Storage request failures

# 2.9.0

Changes:
* Add AnalysisFile.getFormatType(), returning the new AnalysisFileFormat enum. The
  serialized form is unchanged.
* An AnalysisFile whose "format" is absent or unrecognised now deserializes to the new
  UnknownAnalysisFile. Note that re-serializing an UnknownAnalysisFile writes
  "format":"unknown", not the format it was read with. The discriminator that was read is
  preserved on AnalysisFile.getRawFormat().
* Add in index files as part of the Ultima CRAM Generation Workflow


# 2.8.0

Changes:
* Add in optional support for local file storage for Ultima (specified by useGoogleBucket boolean)

Fixes:
* handle missing configuration parameters for Ultima
* properly format Google Bucket "paths" in Ultima pipelineRuns
* don't show consumables where the lot number is missing

# 2.7.0

Changes:
* Add in support for Google Cloud Storage for Ultima
  * only supported filesystem for Ultima
* Pipeline Runs added to Ultima

Changes:
* Handle Ultima container model parsing according to their naming conventions
* Scan sequencer directories round-robin (instead of finishing one before starting the next)

Fixes:
* handle long values for Ultima Output Reads

# 2.6.2

Fixes:
* handle missing Ultima metrics without marking run as unreadable
* return correct error response when deleting unreadable run

# 2.6.1

Fixes:
* "Control Sample Bases > Q30 %" to come from subtable in metrics

# 2.6.0

Changes:
* Add Sample DB support for Ultima
* Add consumables to Ultima Runs
* Add "," to Ultima metrics (1000 -> 1,000) and reduce Total Beads to 6 decimal precision
* Add "Control Sample Bases > Q30 %" Ultima metric
* Update Illumina run directory scanning to be completed in reverse order by run directory name (approximately reverse chronological order)
* Update Ultima run directory scanning to be completed in reverse order by run ID (approximately reverse chronological order)

# 2.5.1

Changes:

* Improve metric format for Ultima runs and include units
  * Number of Beads -> Total Beads (M)
  * Add Indel Rate TT %

Fixes:

* Validate and display error if Ultima configuration parameters are incorrect
* Handle unique status conditions when Ultima runs first start running

# 2.5.0

Changes:

 * Update read the doc links
 * Added initial support for Ultima UG 100 run information
 
# 2.4.0

Changes:

 * Use the DryCartridge part number as the container model for MiSeq i100
 * Use the DryCartridge serial number as the container serial number for MiSeq i100

# 2.3.1

Changes:

 * Clarified behaviour of the cache invalidation endpoint
 * Fixed processing failures for Illumina runs with incomplete XML configuration files

# 2.3.0

Changes:

  * Added consumables with LOT numbers to Illumina runs.

Known Issues:

  * Processing failures for Illumina runs with incomplete XML configuration files

# 2.2.0

Changes:

  * Renamed PacBio "revio" processor to "v2"
  * Adapted PacBio v2 processor to support Vega runs
  * Fixed bad URLs in Swagger docs

# 2.1.1

Changes:

  * Added Sample PacBio Revio test directory
  * Fixed Runs not displaying for PacBio Revio Processors
  * Added custom error page

# 2.1.0

Changes:

  * Added support for parsing and serving Illumina DRAGEN BCLConvert data                            
  * Added RevioPacBioProcessor to scan PacBio Revio runs (experimental; still under development)
  * Update clang in CI from 12 to 14 
  * Fixed Run Scanner's interactive Swagger docs generating incorrect URLs in some configurations
  * Detect new RunErrored status on Novaseq X

# 2.0.1

Changes:

  * Fixed error loading Scheduled, Processing, Unreadable, and File System Error pages
  * Fixed missing Run Scanner metrics

# 2.0.0

Changes:

  * Add invalidation endpoint for individual runs
  * Tomcat 10 is now required

Known Issues:

  * Error loading Scheduled, Processing, Unreadable, and File System Error pages
  * Missing Run Scanner metrics

# 1.16.3

Changes:

  * Added back metrics for Illumina Tests
  * Added test data for NovaSeq X
  * Update tests to include sequencing kits
  * Changed Illumina metrics number format punctuation for consistency
  * Security patches

# 1.16.2

Changes:

  * Update Installation documentation to include ignore directories change
  * Added ability to exclude runs from processing using ignoreSubdirectories field in configuration file
  * Added metric to track good (readable) runs

# 1.16.1

Changes:

  * Fix build parameters for readthedocs config
  * Add metric for run directory readability

# 1.16.0

Changes:

  * NovaSeq X support - improved detection of startDate, completionDate, and containerModel

# 1.15.1

Changes:

  * Fixed detecting wrong indexSequencing for NextSeq 2000 runs

# 1.15.0

Changes:

  * Fixed detection of startDate, containerModel, and indexSequencing for NextSeq 2000 runs
  * Update illumina-interop to 1.2.0

# 1.14.0

Changes:

  * Upgrade to Java 17

# 1.13.3

Changes:

  * Added metric to track last scan start time

# 1.13.2

Changes:
  
  * Removed guava dependency
  * Update spring-beans to 5.3.18
  * Update jackson to 2.13.2

# 1.13.1

Changes:

  * Updated to log4j 2.17.1

# 1.13.0

Changes:

  * Updated to Java 11. Now requires JDK 11 to build. Tomcat also must be using Java 11.

# 1.12.5

Changes:

  * Update dependencies

# 1.12.4

Changes:

  * Fix detecting Oxford Nanopore flow cell model

# 1.12.3

Changes:

  * Detect NovaSeq index sequencing method

# 1.12.2

Changes:

  * Documentation fixes
  * Bugfixes for using ProcessRun on Nanopore runs

# 1.12.1

Changes:

  * Nanopore processor will report null if attribute is empty string

# 1.12.0

  * Log Illumina library exceptions

# 1.11.0

Changes:

  * Attempt to find ONT run status and completion time in final_summary.txt

# 1.10.1

Changes:

  * Fix Illumina scanner reporting sample IDs as pool names

# 1.10.0

Changes:

  * Fix MinION sequencing container models (was previously reporting the sequencing kit instead)
  * Added sequencing kit field for Oxford Nanopore runs
  * Show in red when configuration is bad

# 1.9.0

Changes:

  * Fix version incompatibility which made PromethION runs Unreadable
  * Get Oxford Nanopore sequencer name from files instead of configuration

# 1.8.0

Changes:

  * Export length of all reads in Illumina runs

# 1.7.0

Changes:

  * Capture HiSeq clustering type as the workflow type
  * Convert documentation to readthedocs

# 1.6.2

Changes:

 * Fixed /metrics endpoints
 * All times reported by Run Scanner are now standard datetime strings rather than arrays of integer values

# 1.6.0

Changes:

  * Added user manual and API documentation
  * Added support for MinION output
  * Add runscanner-mystery-files.log
  * Oxford Nanopore runs now contain all directory names between user-specified directory and fast5 location in run alias 
  * Fixed %\>Q30 column labels which were previously labelled as error rates, and added density units to Illumina metrics
  * Removed the Instruments page

# 1.5.0

Changes:

  * Split Oxford Nanopore MinKNOW and Protocol versions into separate fields

# 1.4.5

Changes:

  * Detects PromethION runs under directory format used at PromethION version 19.01.1: in directory structure project/sample/run/[fast5_pass|fast5_fail|etc], 'run' will be used as Run Alias
  * Introduces src/test/resources/fast5cleaner.py, which creates a new fast5 containing only the metadata needed for a test, reducing file size dramatically and protecting sequenced data. Use this to create new 'goldens' for ONT runs.
  * Renames Main to ProcessRuns for clarity

# 1.4.4

Changes:

  * Display info about why configuration is invalid

# 1.4.3

Changes:

  * Updated Oxford Nanopore DTOs
  * Added instructions for deploying to non-root context

# 1.4.2

Changes:

  * Fixed error loading Scanned runs list page

# 1.4.1

Changes:

  * Fixed deserialization of NanoporeNotificationDto
  * Use run alias instead of file name in Scanned list

# 1.4.0

Changes:

  * Add basic processor for MinION
  * Read numbers are non-indexed reads
  * Upgrade interop version
  * Improve PromethION directory scanning performance

# 1.3.0

Changes:

  * Add basic processor for PromethION
  * Change in scheduling policy to avoid spikes in runs metrics

# 1.2.4

Changes:

  * Fix detection of Illumina MiSeq chemistry
  * Add favicon
  * Link run names to DTOs and rename/reorder headers

# 1.2.3

Changes:

  * Expose NovaSeq WorkflowType
  * Return 404 (Not Found) when run does not exist
  * Export number of runs in a failed state

# 1.2.2

Changes:

  * Accept new NovaSeq output pattern
  * Handle latin1 characters in samplesheet

# 1.2.1

Changes:

  * Hide non-standard NovaSeq 'Side' values
 
# 1.2.0

Changes:

  * Report HiSeq and NovaSeq run position

# 1.1.0

Changes:

 * Update NovaSeq flowcell models
 * Add badges to README

# 1.0.1

Changes:

  * Add chemistry for NovaSeq
  * Fix README

# 1.0.0

Changes:

  * Run Scanner becomes a standalone project from MISO
