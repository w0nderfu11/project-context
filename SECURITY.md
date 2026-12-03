# Security Policy

> [!IMPORTANT]
> Read this document before installing, configuring, connecting,
> or using Project Context.
>
> Project Context provides MCP clients with access to local project
> data. Users must understand the security model, access restrictions,
> and known limitations before enabling such access.

## Intended Use

Project Context is a free, non-commercial, open-source tool
designed for personal development and trusted local environments.

The application provides controlled access to registered local
projects through the Model Context Protocol (MCP).

Project Context is not intended to serve as:

- A security sandbox.
- A multi-tenant filesystem gateway.
- A public filesystem access service.
- An isolation mechanism for untrusted local processes.
- A replacement for operating system security controls.

## Security Model

Project Context implements application-level filesystem
access restrictions.

The current implementation includes:

- Read-only MCP operations.
- Registered project root boundaries.
- Canonical filesystem path validation.
- Path traversal restrictions.
- Symbolic link restrictions.
- Global and per-project access policies.
- Filesystem access validation.
- Strict JSON configuration validation.
- Atomic replacement of individual configuration files.
- Fail-closed application startup when required configuration is invalid
  or missing.
- Bounded file reading and content search.
- Resource limits for supported MCP operations.
- Sanitized errors for supported filesystem operations.

Access policies restrict access through Project Context.
They do not replace operating system permissions or prevent
other applications from accessing local files.

## Configuration Security

Project registrations and access policies are stored in external JSON
files. The application currently loads `config/projects.json` and
`config/policy.json` relative to its working directory, independently
of registered project roots.

Both files must be present and valid before the MCP server starts.
Invalid project registrations, an empty project registry, and access
policy references to unregistered projects prevent application startup.

Configuration loading rejects malformed JSON, duplicate JSON keys,
unknown properties, missing or null required properties, and invalid
configuration values. Configuration file access includes path validation
and symbolic link restrictions.

Configuration stores use temporary files in the destination directory
and atomic replacement. If atomic replacement is unavailable, saving
fails rather than falling back to a non-atomic replacement.

Project and policy configuration management is local administrative
functionality. No MCP tools are provided for adding or removing project
registrations, modifying access policies, or writing or deleting files.
Removing a project registration through the local configuration service
does not delete the project's files. Removal is rejected when the
persisted access policy contains an entry for that project.

Protect both configuration files and their parent directories against
unauthorized modification using operating system permissions.
Anyone able to modify these files may change which projects and files
become accessible after the next application startup.

Project configuration files may contain sensitive local paths and policy
information. If stored within a registered project, they are not
automatically excluded from MCP access. Configure explicit exclusions
where necessary and do not commit private configuration to public
repositories.

## Known Limitations

### Trusted Local Environment

Project Context assumes that the local filesystem, operating
system, and execution environment are trusted.

The application is not designed to protect against malicious
local processes operating with sufficient filesystem permissions.

### Filesystem Race Conditions

Filesystem path validation and subsequent filesystem operations
are not atomic.

Concurrent filesystem modifications may introduce time-of-check
to time-of-use (TOCTOU) race conditions.

Existing path validation and symbolic link restrictions reduce
filesystem access risks but do not guarantee isolation against
concurrent malicious filesystem modifications.

This is a known architectural limitation of the current
filesystem access model.

### Access Policy Configuration

Access policies depend on user-provided configuration.
An empty access policy does not provide additional exclusions
within registered project boundaries.

Users must explicitly configure exclusions for sensitive files
and directories that should not be accessible through MCP.

Git ignore rules do not restrict MCP filesystem access.
Sensitive files and directories must be excluded explicitly
through access policy configuration.

### Configuration Updates

The active project registry and access policy are loaded at startup.
Changes to configuration files do not affect a running MCP server
until it is restarted.

Removing a project registration or adding an exclusion on disk does
not immediately revoke existing MCP access. Stop the server when
immediate revocation is required, and restart it with the updated
configuration before reconnecting clients.

Atomic replacement applies to individual configuration files only.
Updates to project and policy configuration are not a single
transaction. Concurrent edits by independent configuration services,
application instances, or external processes are not coordinated.
Users should avoid concurrent configuration changes and keep both
files consistent.

### External MCP Clients

Project Context does not control how external MCP clients
process, store, transmit, or retain information returned
by the application.

Connecting an external MCP client may result in local project
data being transferred outside the local environment.

Users must review the security and privacy practices of
connected clients and services.

### Resource Limits

Resource limits reduce excessive resource consumption but
do not provide absolute protection against resource exhaustion.

Search deadlines are cooperative and may be affected by
blocking filesystem operations or operating system behavior.

## Recommended Usage

Users should:

- Register only projects intended for MCP access.
- Connect only trusted MCP clients.
- Configure appropriate filesystem access policies.
- Exclude credentials, secrets, private keys, and sensitive files.
- Protect configuration files and directories from unauthorized changes.
- Use a trusted working directory when starting the application.
- Keep private project registrations and access policies out of public
  repositories and exclude sensitive configuration files from MCP access.
- Avoid concurrent configuration edits and restart the server after
  changing project registrations or access policies.
- Review active access policies before connecting external clients.
- Run the application with ordinary operating system permissions.
- Avoid running the application with elevated privileges.
- Secure network connections, authentication, and tunnels.
- Avoid exposing the MCP endpoint directly to the public Internet.
- Maintain backups of important project data and configuration files.
- Keep the operating system, Java runtime, and dependencies updated.

## Development Status

Versions prior to 1.0.0 represent development milestones.

The application may contain defects, incomplete functionality,
and limitations that have not yet been identified.

Security controls and implementation details may evolve
during development.

## Reporting Security Vulnerabilities

Security reports are welcome.

When reporting a potential security vulnerability, include:

- The affected Project Context version.
- The operating system and Java version.
- The affected functionality or MCP tool.
- A description of the issue and its potential impact.
- Steps required to reproduce the issue.

Use GitHub private vulnerability reporting when available.

Do not publicly disclose credentials, sensitive project data,
or exploit details before the issue has been evaluated.

## Disclaimer

Project Context is provided under the MIT License.

The software is provided as is, without warranties or guarantees,
subject to the terms of the license and applicable law.

Users are responsible for evaluating the suitability of the
software for their intended use, configuring access restrictions,
and securing their local environment.

Use of Project Context is at the user's own discretion and risk.

See [LICENSE](LICENSE) for the applicable license terms.