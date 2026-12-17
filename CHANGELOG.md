# Changelog

All notable changes to Project Context will be documented
in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and the project follows [Semantic Versioning](https://semver.org/).

Versions prior to 1.0.0 represent development milestones.

## Unreleased

## 1.0.0 - 2026-12-17

### Added
- Structured diagnostics for skipped directories and unclassified
  entries in `get_current_tree` and `search` responses.
- Traversal and response size limits for directory listings
  and file searches.
- Scan limit for line range reads.

### Changed
- Separated filesystem errors from resource limit reporting in
  directory listings, file searches, and content searches.
- Included response metadata and JSON escaping in response
  size calculations.
- Centralized filesystem path validation and resource limits.
- Validated batch sizes before processing individual read requests.

### Fixed
- Corrected line range overflow handling and UTF-8 decoding
  at the scan boundary.
- Prevented non-integer port values from being accepted
  in application settings.
- Corrected configuration loading and saving through directory
  aliases on case-insensitive macOS volumes.

### Security
- Prevented access to sibling directories differing only in case
  on case-sensitive Windows filesystems.
- Persisted canonical project root paths during registration.
- Rejected non-canonical or redirected project roots during
  MCP server startup.
- Extended symbolic link validation to parent directories
  of configuration files.
- Rejected MCP requests containing an `Origin` header before
  session creation or removal.
- Removed local filesystem paths from file read error messages.

## 0.9.0 - 2026-12-14

### Added
- JavaFX desktop application.
- Desktop application lifecycle and graceful shutdown handling.
- MCP server lifecycle management with start, stop, and restart
  operations.
- Server state indicators and operation progress feedback.
- Active MCP endpoint display and clipboard copying.
- Persistent application settings through `config/settings.json`.
- Configurable MCP server port.
- Automatic initialization of missing application settings.
- Initial empty project and access policy configuration for
  the desktop application.
- Application-wide background operation management.
- Restart-required detection based on persisted and active
  configuration snapshots.
- Desktop navigation with four dedicated sections:
    - Projects.
    - Access Policy.
    - Settings.
    - About.
- Project management interface with directory selection,
  registration, removal, and refresh operations.
- Global and per-project access policy management interface.
- Management of file name, extension, file path, and directory
  path exclusion rules.
- Server settings interface with port validation and persistence.
- Application resource limit information.
- Application information, version display, license information,
  and external documentation links.
- Application version loading from Maven build metadata.
- Shared operation status component with loading and error states.
- Confirmation dialogs for project removal, exclusion rule removal,
  and server restart.
- Dedicated JavaFX stylesheets and responsive application layout.

### Changed
- Separated desktop application lifecycle from MCP server lifecycle.
- Refactored MCP server initialization and runtime management.
- Introduced a centralized application service for local
  configuration and server management.
- Allowed the desktop application to operate without registered
  projects while preserving server startup validation.
- Preserved active server configuration until server restart.
- Improved configuration validation and error reporting.
- Reorganized core and GUI implementation packages.
- Centralized background operation execution and GUI busy state
  management.
- Reduced duplicated GUI status and progress indicator logic.
- Preserved all 11 existing read-only MCP tool contracts.
- Updated cross-platform CI to execute JavaFX-enabled tests.
- Added virtual display support for JavaFX testing on Linux.

### Fixed
- Improved server lifecycle state transitions and recovery
  after operation failures.
- Improved server resource cleanup during shutdown.
- Corrected restart-required state handling after configuration
  changes, configuration reversion, and server restart.
- Prevented conflicting GUI operations during background execution.
- Corrected deferred configuration loading when switching tabs
  during active background operations.
- Improved project selection and removal behavior.
- Preserved access policy scope selection during configuration
  refresh.
- Improved GUI recovery after configuration loading and
  persistence failures.
- Handled configuration reload failures separately from
  unsuccessful settings persistence.
- Corrected layout, tooltip, loading indicator, and control
  state behavior across the desktop application.

### Security
- Preserved IPv4 loopback-only MCP server binding.
- Preserved read-only MCP access and existing filesystem
  boundary restrictions.
- Kept project registration, access policy management,
  application settings, and server lifecycle management local.
- Preserved strict JSON configuration validation and atomic
  configuration file replacement.
- Prevented MCP server startup with an empty or invalid
  project registry.
- Preserved project-specific access policy integrity during
  project registration removal.
- Added visible restart-required notifications for detected
  pending configuration changes.
- Documented application settings, server lifecycle behavior,
  network security, and configuration update limitations
  in `SECURITY.md`.

### Testing
- Added application settings and persistence tests.
- Added application service and server lifecycle tests.
- Added JavaFX application lifecycle tests.
- Added background operation execution and shutdown tests.
- Added GUI component and integration tests for server controls,
  project management, access policy management, and settings.
- Added About view and application navigation integration tests.
- Verified configuration persistence, restart semantics,
  active configuration isolation, and error recovery.
- Verified deferred configuration loading and background
  operation state management.
- Completed manual functional testing of the desktop application.
- Verified external documentation links.
- 805 tests, 757 passed, 48 skipped, zero failures and errors
  in the local Windows test run.

## 0.8.5 - 2026-12-03

### Added
- Persistent project registration through external JSON configuration.
- Local project configuration management for adding and removing
  registered projects.
- Immutable project configuration snapshots with deterministic
  project ordering.
- Shared typed JSON configuration persistence through
  `JsonConfigurationStore`.
- Centralized project registration validation through
  `ProjectRegistrationValidator`.

### Changed
- Replaced hardcoded project registrations with `config/projects.json`.
- Decoupled configuration file locations from registered project roots.
- Loaded project registrations and access policies from the application's
  working directory at startup.
- Migrated policy configuration persistence to the shared JSON store.
- Preserved active project registry and access policy snapshots until
  application restart.
- Published local configuration changes in memory only after successful
  persistence.
- Preserved all 11 existing read-only MCP tool contracts.
- Refined internal service and test implementations.
- Completed the persistent configuration backend for future GUI
  integration.

### Fixed
- Eliminated redundant project registry initialization during
  configuration validation at startup.
- Allowed removal of stale project registrations when their
  root directories no longer exist.
- Decoupled access policy reference validation from filesystem
  availability while preserving validation of remaining projects.

### Security
- Enforced strict JSON parsing, configuration path validation,
  and symbolic link restrictions for both configuration stores.
- Preserved atomic configuration file replacement and temporary
  file cleanup on save failures.
- Prevented startup when required configuration files are missing,
  invalid, or inconsistent with registered projects.
- Rejected removal of project registrations referenced by the
  persisted access policy.
- Preserved access policy integrity when removing stale project
  registrations.
- Kept project registration and access policy management local,
  without exposing configuration mutation through MCP.
- Documented configuration protection requirements, restart semantics,
  and limitations of concurrent configuration updates in `SECURITY.md`.

### Testing
- Added shared JSON persistence, project configuration, project
  configuration management, and application startup tests.
- Verified configuration validation, immutable snapshots, persistence
  failure handling, and concurrent updates within a configuration service.
- Added five regression tests covering stale project registration
  removal, remaining project validation, and access policy integrity.
- Verified all 11 MCP tools through live MCP execution.
- Verified multi-project registration, global and per-project access
  policies, project boundary isolation, and configuration application
  after restart through live MCP execution.
- 639 tests, 591 passed, 48 skipped, zero failures and errors
  in the local Windows test run.

## 0.8.0 - 2026-12-02

### Added
- File metadata retrieval through the `get_file_metadata` MCP tool.
- Structured file metadata containing canonical file path,
  file size in bytes, and last modification time.
- Recursive file content search through the `search_content`
  MCP tool.
- Literal and regular expression content matching.
- Case-sensitive and case-insensitive content search.
- Support for multiple file extensions and optional
  directory scope.
- Numbered matching lines with optional surrounding context.
- Structured content search results grouped by file.
- Search summaries containing scan statistics, skipped entries,
  truncation indicators, and resource limit reasons.
- Cross-platform GitHub Actions CI for Windows, Linux, and macOS.
- Automated Java 21 builds and Maven test execution.
- Maven dependency caching and Surefire test report artifacts.
- Documentation for CI usage and local validation.

### Changed
- Changed the project license from Apache License 2.0
  to the MIT License.
- Reorganized application services, DTOs, and enums into
  feature-specific packages.
- Introduced bounded UTF-8 content processing.
- Added deterministic content search traversal.
- Introduced content search resource limits:
    - 30 matching lines per file.
    - 100 matching lines per request.
    - 5 surrounding context lines on each side.
    - 30-second cooperative search deadline.
    - 256 KiB structured response size limit.
- Added partial search results when resource limits are reached
  or filesystem entries cannot be processed.

### Fixed
- Cross-platform temporary path canonicalization in MCP tool tests.
- Preserved completed search results during deadline expiration.
- Corrected provisional search result handling when deadline
  expiration coincides with a file closing failure.

### Security
- File metadata retrieval enforces existing project boundaries
  and access policy restrictions.
- Content search enforces global and per-project access policies.
- Preserved canonical path validation and symbolic link restrictions.
- Added RE2/J-based regular expression matching to prevent
  catastrophic backtracking.
- Sanitized content search errors and filesystem diagnostics.
- Preserved read-only MCP operations.
- Documented the security model and known architectural limitations
  in `SECURITY.md`.

### Testing
- Added file metadata service, tool, and integration tests.
- Verified the file metadata test suite across all three supported
  operating systems.
- 415 tests per platform with zero failures and errors.
- Added content search service, tool, and MCP-over-HTTP
  integration tests.
- Added deterministic deadline, concurrency, encoding,
  and resource limit tests.
- Verified content search through live MCP execution.
- 24 live E2E scenarios passed, 2 not tested, zero failures.
- 572 tests, 526 passed, 46 skipped, zero failures and errors.

## 0.7.9 - 2026-11-23

### Added
- Centralized filesystem access policy for registered projects.
- Global and per-project exclusion rules.
- Support for four exclusion types:
    - Exact file names.
    - File extensions.
    - Relative file paths.
    - Recursive directory paths.
- External JSON-based policy configuration.
- Policy configuration validation and atomic persistence.
- Read-only policy inspection through the `get_access_policy`
  MCP tool.

### Changed
- Integrated access policy enforcement into:
    - Full-file reading.
    - File range reading.
    - Batch file reading.
    - Batch range reading.
    - File search.
    - Directory listing.
- Active access policies are loaded once at application startup.
- Excluded filesystem entries are filtered from search results
  and directory listings.
- Added case-insensitive exclusion matching and path normalization.

### Fixed
- Preserved descriptive access-denied errors during range reading.
- Improved filesystem error sanitization.

### Security
- Global exclusions cannot be overridden by project-specific rules.
- Preserved project boundary and symbolic link protections.
- Restricted access to explicitly excluded filesystem entries.
- Kept MCP policy inspection strictly read-only.

### Testing
- Added policy matching, configuration, persistence, security,
  and MCP-over-HTTP integration tests.
- Validated access policy behavior through live MCP execution.
- 384 tests, 344 passed, 40 skipped, zero failures and errors.

## 0.7.6 - 2026-11-20

### Added
- Centralized filesystem path resolution through
  `ProjectPathResolver`.
- Dedicated filesystem path violation exception.

### Changed
- Unified project boundary and canonical path validation.
- Integrated the shared path resolver into file reading,
  file search, and directory listing services.
- Reorganized application DTOs and enums.
- Preserved batch reading delegation to existing file services.
- Reduced duplicated filesystem validation logic.

### Security
- Centralized symbolic link and project boundary protections.
- Improved consistency of filesystem access validation.

### Testing
- Added filesystem security and regression tests.

## 0.7.0 - 2026-11-19

### Added
- Project discovery through the `list_projects` MCP tool.
- Sorted registered project labels.
- Bounded line range reading through the `read_file_range`
  MCP tool.
- Batch file reading through the `read_files` MCP tool.
- Batch range reading through the `read_file_ranges` MCP tool.
- Structured batch requests and results.
- Independent success and failure handling for batch entries.
- Validation of batch size and duplicate entries.

### Changed
- Introduced shared readable-file validation.
- Added a maximum range size of 300 lines.
- Added a 256 KiB file size limit for bounded reading.
- Preserved input order in batch results.
- Improved structured MCP error responses.

### Security
- Enforced existing filesystem boundaries across single
  and batch reading operations.
- Introduced bounded reading to prevent excessive resource usage.

### Testing
- Added direct MCP tool contract tests.
- Expanded project registry and discovery test coverage.
- Added range and batch reading unit tests.
- Expanded MCP-over-HTTP integration coverage.
- Verified batch operations through live MCP execution.

## 0.6.0 - 2026-08-19

### Added
- Recursive project file search through the `search` MCP tool.
- Case-insensitive partial file name matching.
- File extension filtering.
- Optional directory scope for targeted searches.
- Absolute file paths in search results.
- Non-recursive directory listing through the `get_current_tree`
  MCP tool.
- Classification of directory entries as files or directories.

### Security
- Enforced registered project boundaries during filesystem search
  and directory listing.
- Added canonical path validation for filesystem traversal.

### Testing
- Added file search and directory listing service tests.
- Expanded MCP-over-HTTP integration coverage.

## 0.5.0 - 2026-08-17

### Added
- Secure file reading through the `read_file` MCP tool.
- File access backed by registered project roots.
- Preservation of original text content and formatting.
- File reading service integration with application startup
  and the MCP server.

### Security
- Enforced registered project root boundaries.
- Introduced real-path validation to prevent symbolic link escapes.
- Validated file existence, readability, and regular file type.

### Testing
- Added file reading service and MCP-over-HTTP integration tests.

## 0.4.0 - 2026-08-17

### Added
- Immutable multi-project registry.
- Project registration using unique labels and canonical
  root directories.
- Atomic registry initialization.
- Registered project root lookup.
- Project registration logging.

### Changed
- Validated project labels and filesystem root paths.
- Introduced canonical root resolution through Java NIO.
- Improved MCP ping tool metadata, annotations,
  and structured output schema.

### Security
- Rejected invalid project registrations.
- Established registered project roots as the foundation
  for filesystem access boundaries.

### Testing
- Added comprehensive project registry contract tests.
- Expanded ping tool contract coverage.

## 0.3.0 - 2026-08-16

### Changed
- Refined application bootstrap and MCP server lifecycle.
- Improved separation between application services
  and infrastructure.
- Prepared application architecture for project-related
  capabilities.
- Completed HTTP transport and MCP integration hardening.

### Testing
- Expanded MCP initialization and tool execution coverage.

## 0.2.5 - 2026-08-16

### Changed
- Hardened MCP server and HTTP transport integration.
- Improved dependency validation and server lifecycle management.
- Resolved MCP server version from Maven project metadata.

### Testing
- Expanded MCP initialization, session handling,
  and ping execution tests.
- Improved HTTP transport integration coverage.
- Added Jetty lifecycle and graceful shutdown tests.

## 0.2.1-SNAPSHOT - 2026-08-16

### Changed
- Hardened Jetty HTTP server lifecycle.
- Introduced host, port, and handler configuration validation.
- Retained the active server connector.
- Added reporting of the actual bound server port.
- Implemented graceful shutdown with a bounded stop timeout.
- Enabled server shutdown during JVM termination.

### Testing
- Added dynamic port and invalid configuration tests.
- Expanded server lifecycle test coverage.

## 0.2.0-SNAPSHOT - 2026-08-16

### Added
- Initial end-to-end MCP server implementation.
- Jetty-based HTTP server.
- Streamable HTTP MCP transport.
- Dedicated `/mcp` endpoint.
- Application-level ping service.
- Public `ping` MCP tool.
- MCP server integration with ChatGPT.

### Testing
- Added initial server, transport, and MCP integration tests.
- Verified MCP initialization over HTTP.
- Verified live MCP tool invocation through an OpenAI tunnel.

## 0.1.0-SNAPSHOT - 2026-08-11

### Added
- Initial Project Context Maven project structure.
- Java 21 build configuration.
- UTF-8 source encoding.

### Changed
- Replaced the initial Maven skeleton version `1.0-SNAPSHOT`
  with `0.1.0-SNAPSHOT`.
