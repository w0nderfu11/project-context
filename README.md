# Project Context

Project Context is a read-only [MCP](https://modelcontextprotocol.io/) server
for local development projects. MCP clients can search source code, inspect
directories and read files from projects you register in the JavaFX desktop
application.

## Quick start

Install JDK 21 and run the Maven Wrapper from the repository root.
Maven downloads JavaFX and the other dependencies on the first run.

| Platform | Start the desktop application |
| --- | --- |
| Windows (PowerShell) | `.\mvnw.cmd javafx:run` |
| macOS / Linux | `sh ./mvnw javafx:run` |

1. Open **Projects** and register a directory under a name such as `backend`.
2. Open **Access Policy** and exclude sensitive files and directories.
   Review the [security policy](SECURITY.md) before starting the server.
   Project Context does not apply `.gitignore` rules.
3. Start the server and copy the endpoint shown in the application.
4. In your MCP client, select **Streamable HTTP** and enter the endpoint.
   The default is `http://127.0.0.1:8765/mcp`.
5. Call `list_projects` to confirm that the client can see `backend`.

The endpoint is local to the machine running Project Context. It has no
authentication. Requests with an `Origin` header receive HTTP 403.

## Searching a project

To find references to `OrderService` across Java and Kotlin files, call
`search_content` with these arguments.

```json
{
  "projectName": "backend",
  "query": "OrderService",
  "extensions": ["java", "kt"],
  "caseSensitive": true,
  "contextLines": 2
}
```

Omit `directoryPath` to search the entire project. To narrow the search,
supply an absolute directory path on the server. Use the returned
`filePath` and line numbers with `read_file_range` to inspect a match.

Check `summary.skipped` before treating an empty result as proof that a
symbol is absent. A search can skip unreadable files even when
`summary.truncated` is false. If a resource limit stopped the search,
`summary.limitReasons` identifies the limit.

## MCP tools

| Tool | Purpose |
| --- | --- |
| `ping` | Check server availability. |
| `list_projects` | List registered project names. |
| `get_access_policy` | Inspect active global and per-project exclusions. |
| `get_current_tree` | List the immediate children of a directory. |
| `search` | Find files by full or partial name and extension. |
| `search_content` | Search UTF-8 text with a literal string or regular expression. |
| `get_file_metadata` | Inspect file attributes without reading the contents. |
| `read_file`, `read_files` | Read one or more files. |
| `read_file_range`, `read_file_ranges` | Read selected line ranges. |

## Configuration

The desktop application stores configuration under `config/` in the
working directory. Start it from the same directory on subsequent runs.

| File | Contents |
| --- | --- |
| `projects.json` | Project names and canonical root paths |
| `policy.json` | Global and per-project exclusions |
| `settings.json` | Server port |

Restart the server to apply changes. To revoke access immediately, stop
the server before editing the configuration. Use `get_access_policy` to
verify the active rules after restarting.

## Tests

Run `sh ./mvnw clean verify` on macOS or Linux, or
`.\mvnw.cmd clean verify` on Windows. Add `"-Djavafx.tests=true"` to
include desktop tests. On headless Linux, run the command under
`xvfb-run -a`.

## License

[MIT](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Changelog](CHANGELOG.md)
