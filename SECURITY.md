# Security Policy

Project Context is intended for use on a trusted development machine.
It runs with the filesystem permissions of the user who starts it.
Run it without elevated privileges and register only the directories
you intend to share.

## What clients can access

Every client that can reach the endpoint has the same access. Clients
can list registered project names, inspect active exclusion rules, search
directories and read permitted files and metadata. Results can include
absolute paths. Excluding a file does not hide the exclusion rule itself.

MCP tools cannot modify project files, edit configuration or control
the server. A client may still transmit or retain anything it reads.
Review the client's data handling policy before connecting it.

## Network access

The server listens on IPv4 loopback at `127.0.0.1`. The default endpoint
is `http://127.0.0.1:8765/mcp`. The port is configurable.

- The endpoint has no authentication or TLS. Other processes on the
  same machine can connect, including processes run by other users.
- Requests containing an `Origin` header are rejected with HTTP 403.
  Clients can omit that header, so this check cannot establish identity.
- Do not expose the endpoint directly to the Internet. If you forward
  it through a proxy or tunnel, enforce authentication, encryption and
  access restrictions at the forwarding layer.

## Project roots and exclusions

Registration saves the canonical path of the selected directory. At
startup the server validates each saved root and refuses to start if a
root is missing, redirected or no longer canonical. When upgrading from
an earlier version, check the affected entry in `config/projects.json`
against the intended directory before updating it. Preserve the project
name so its policy rules still apply.

Project paths are checked against the registered root. The server
compares canonical path components exactly, including case, and rejects
symbolic links during file access. Search and directory listing operations
skip symbolic links.

Global exclusions apply to all projects. Project-specific rules add
further exclusions by file name, extension, file path or directory path.
An empty policy adds no restrictions. Git ignore rules have no effect.

Before starting the server, review each root for credentials, private
keys, environment files, repository history and local configuration.
If you register Project Context itself, explicitly exclude its `config/`
directory. Configuration files receive no automatic exclusion.

## Applying access changes

The server reads configuration at startup. Removing a project or adding
an exclusion while the server is running leaves the previous access in
effect until restart. External file edits are not monitored continuously.

To revoke access immediately, stop the server first. Update the project
or policy, restart the server and verify the active configuration with
`list_projects` and `get_access_policy`. Stopping the server disconnects
active sessions. It cannot revoke data already returned to a client.

## Configuration files

Protect the working directory and its parents against unauthorized
changes. Anyone who can modify the following files can affect the next
server startup.

- `config/projects.json` defines the registered project roots.
- `config/policy.json` defines the exclusions.
- `config/settings.json` defines the listening port.

The desktop application creates empty project and policy files only
when both are missing. It initializes missing settings with defaults.
The server requires at least one valid project and rejects invalid or
inconsistent configuration. Review existing files before replacing a
missing file or restoring a backup.

Configuration paths are checked for symbolic links, including in parent
directories. Each file is replaced atomically. A save fails if the
filesystem does not support atomic replacement. Changes across multiple
files are not transactional. Avoid concurrent edits from another
application instance or an external editor.

## Known limitations

### Filesystem races

Path validation and file access are separate operations. A local process
can replace a file or directory between those operations (TOCTOU).
Canonical paths do not pin a directory to its original filesystem object.
Do not rely on Project Context to isolate files from untrusted local
processes that can modify the directory tree.

### Resource limits

Reads, listings and searches have size and traversal limits. Search
deadlines are cooperative. A blocking filesystem operation can delay
completion beyond the deadline. These limits cannot prevent all forms
of resource exhaustion.

## Reporting security vulnerabilities

Use GitHub private vulnerability reporting when available. Include the
Project Context version, operating system, Java version, affected tool or
component, expected and actual behavior, impact and reproduction steps.

Use sample files and redact private paths, credentials and project data.
Avoid publishing exploit details before the issue has been evaluated.

Project Context is provided under the [MIT License](LICENSE).
