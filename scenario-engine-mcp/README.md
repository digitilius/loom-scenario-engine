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
Spring AI. The process speaks the legacy SDK 2.2 `initialize` handshake.

Two entrypoints share the module:

- `loom-mcp-authoring` validates DSL 2.2 YAML without starting an application.
- `loom-mcp` is the runtime server. A host embeds the Java API; the
  standalone example host is `examples/mcp-host` (later change).

## Build

From the repository root:

```bash
./gradlew :scenario-engine-mcp:installDist
```

Launchers:

- `scenario-engine-mcp/build/install/loom-mcp-authoring/bin/loom-mcp-authoring`
- `scenario-engine-mcp/build/install/loom-mcp/bin/loom-mcp` (requires a host)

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

## Runtime server

The host passes its scenario registry, session store, engine factory, and
controllers. This module does not start Spring and does not create a store.

```java
LoomMcpRuntime runtime = LoomMcpRuntime.builder()
        .registry(registry)
        .store(store)
        .engines(engineFactory)
        .controllers(controllers)
        .seedAllowlist(Set.of())
        .build();
McpSyncServer server = LoomMcpServer.start(runtime, System.in, System.out);
```

`sessionId` is `mcp:` plus a high-entropy handle and is the Loom
`instanceId`. Unknown handles return `SESSION_NOT_FOUND`. Calls on one
handle are serialized. `seed.session` accepts only the host allowlist
(empty by default) and rejects `__ui.*` keys.

| Tool | Input | Output |
|------|--------|--------|
| `loom_list_scenarios` | `{}` | `{ scenarios: [{ id, start }], root }` |
| `loom_start_session` | `{ scenarioId?, locale?, seed?: { session?: {} } }` | `{ sessionId, screen }` |
| `loom_get_state` | `{ sessionId }` | `{ screen }` |
| `loom_submit` | `{ sessionId, actionId? \| choice?: { value } \| text? \| page? }` | `{ screen }` or `{ done: true }` |
| `loom_get_history` | `{ sessionId, limit?: 20 }` | brief entries, no session context |
| `loom_end_session` | `{ sessionId }` | `{ ended: true }` |

`screen` follows the agent design: `mode`, `text`, `prompt`, `input`,
`actions[{id,label,kind}]`, `notices`. Action ids are valid only for that
screen of that session. `loom_submit` checks the current screen, then
dispatches through `InputEvents`. Text when `mode` is not `INPUT` is
`ACTION_NOT_ALLOWED` before dispatch.

Runtime resource: `loom://runtime/scenarios` (ids only). YAML and session
context are not published. Prompt: `continue_dialog`.

`loom-mcp` without a host exits with code 2. Stdout is JSON-RPC only.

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

See [docs/mcp.md](../docs/mcp.md), [docs/validate.md](../docs/validate.md),
and the [agent skill](../docs/spec/agent-skill/SKILL.md).
