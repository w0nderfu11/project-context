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
- Bounded file reading and content search.
- Resource limits for supported MCP operations.
- Sanitized errors for supported filesystem operations.

Access policies restrict access through Project Context.
They do not replace operating system permissions or prevent
other applications from accessing local files.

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
- Review active access policies before connecting external clients.
- Run the application with ordinary operating system permissions.
- Avoid running the application with elevated privileges.
- Secure network connections, authentication, and tunnels.
- Avoid exposing the MCP endpoint directly to the public Internet.
- Maintain backups of important project data.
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
