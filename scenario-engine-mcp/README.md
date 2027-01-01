<!--
Copyright 2026 Stanislav Makarov

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
-->

# scenario-engine-mcp

Experimental MCP stdio servers for Loom. This module is pre-1.0 and is not
in the Maven Central 0.2.0 aggregation. There is no HTTP transport and no
Spring AI.

`loom-mcp-authoring` lets an agent validate DSL 2.2 YAML without starting
an application. Runtime tools (`loom_*`) arrive in a later change of this
module. The process speaks the legacy SDK 2.2 `initialize` handshake.

## Build

From the repository root:

```bash
./gradlew :scenario-engine-mcp:installDist
```

Launchers:

- `scenario-engine-mcp/build/install/loom-mcp-authoring/bin/loom-mcp-authoring`
- `scenario-engine-mcp/build/install/loom-mcp/bin/loom-mcp` (runtime stub)

## Authoring server

```bash
scenario-engine-mcp/build/install/loom-mcp-authoring/bin/loom-mcp-authoring --root /path/to/project
```

`--root` defaults to the process working directory. Tools read files only
under that directory. `..` and symlink escapes return `PATH_DENIED`.
Stdout is JSON-RPC only. Logs go to stderr.

| Tool | Role |
|------|------|
| `validate_yaml` | Validate one YAML string. Result is the `ScenarioDocuments` report. |
| `validate_files` | Validate files or directories. Optional `bindings` runs L3 and returns the CLI envelope. |
| `dry_run` | L4 static graph walk with stubs. |
| `list_diagnostic_codes` | Stable codes, hints, and default severity. |
| `get_dsl_spec` | Packaged DSL 2.2 specification or one section. |
| `get_dsl_schema` | Packaged DSL 2.2 JSON Schema. |

Resources, served from the module classpath:

- `loom://dsl/2.2/spec`
- `loom://dsl/2.2/schema`
- `loom://dsl/2.2/skill`
- `loom://diagnostics/codes`

Prompt: `author_scenario`.

A document error is not a JSON-RPC error: `isError` is `false` and
`structuredContent.ok` is `false`. Path and size refusals set `isError`.

## Cursor `mcp.json`

```json
{
  "mcpServers": {
    "loom-authoring": {
      "command": "/absolute/path/to/loom-scenario-engine/scenario-engine-mcp/build/install/loom-mcp-authoring/bin/loom-mcp-authoring",
      "args": ["--root", "/absolute/path/to/your-project"]
    }
  }
}
```

See [docs/validate.md](../docs/validate.md) and the
[agent skill](../docs/spec/agent-skill/SKILL.md).
