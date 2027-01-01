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

# MCP stdio servers

The `scenario-engine-mcp` module provides Model Context Protocol (MCP)
servers over **stdio**. There is no HTTP transport in this module, no Spring
AI, and no network listener. Stdout carries JSON-RPC only; log lines go to
stderr.

The module is **experimental** and pre-1.0. It lives in this repository and
CI. It is **not** part of the Maven Central 0.2.0 aggregation. See
[API stability](api-stability.md#experimental-mcp-module).

Authoring YAML and driving a live dialog are **two separate MCP surfaces** with
different security roots. Do not register both on the same agent task unless
you understand which one you need. The [agent skill](spec/agent-skill/SKILL.md)
describes when to use each.

## Protocol revision

The servers use the official MCP Java SDK 2.2.x with the **legacy** server
API and `StdioServerTransportProvider` (the `initialize` handshake current
IDE clients expect). A **modern** stdio transport (`StdioMcpTransport`, protocol
2026-07-28) may follow in a later change after client verification. This
document does not describe HTTP servlet MCP; that is a later phase
(`scenario-engine-mcp-starter`).

Build launchers from the repository root:

```bash
./gradlew :scenario-engine-mcp:installDist
```

| Launcher | Role |
|----------|------|
| `scenario-engine-mcp/build/install/loom-mcp-authoring/bin/loom-mcp-authoring` | Authoring: validate YAML without an application |
| `scenario-engine-mcp/build/install/loom-mcp/bin/loom-mcp` | Runtime: requires a host that embeds `LoomMcpRuntime` |

Module-level notes also live in
[scenario-engine-mcp/README.md](../scenario-engine-mcp/README.md).

## Authoring server (`loom-mcp-authoring`)

**Purpose:** an agent writes or edits DSL 2.2 YAML and checks it **without**
starting Spring or loading host controllers.

```bash
scenario-engine-mcp/build/install/loom-mcp-authoring/bin/loom-mcp-authoring \
  --root /path/to/project
```

`--root` defaults to the process working directory. Every filesystem path in
tool arguments must resolve **under** that root after normalization. `..` and
symlink escapes return `PATH_DENIED` with `isError: true`. The server does not
write files and does not start a Java host.

### Authoring tools

Each tool declares JSON Schema 2020-12 `inputSchema` and `outputSchema`. On
success, the result includes `structuredContent` and a text copy of the same
JSON.

| Tool | Input | Output |
|------|--------|--------|
| `validate_yaml` | `yaml` (required), optional `source`, optional `fragmentsYaml` | `ValidationReport`: `{ ok, dsl, issues[] }` — same shape as `ScenarioDocuments` / `loom-validate` L0–L2 JSON |
| `validate_files` | `scenarios` (required array of paths), optional `fragments`, optional `bindings`, optional `level` (`document` \| `set` \| `bindings`) | Extended envelope when L3/L4 run: `{ ok, dsl, level?, bindings?, issues[], dryRun? }` — same semantics as [Validate scenario YAML](validate.md) |
| `dry_run` | `scenariosDir` (required), optional `fragmentsDir`, optional `fromStep`, optional `depth` | Envelope with `dryRun` graph after L0–L2 succeed |
| `list_diagnostic_codes` | optional `prefix` (for example `REF_` or `BIND_`) | `{ codes: [{ code, hint, severityDefault }] }` |
| `get_dsl_spec` | optional `section` (for example `2.4`); omit for table of contents | `{ text, section }` |
| `get_dsl_schema` | `{}` | Packaged DSL 2.2 JSON Schema as a JSON object |

`validate_yaml` does not read the workspace disk except for inline
`fragmentsYaml`. `validate_files` and `dry_run` read only paths under
`--root`.

### Authoring resources

Served from the module classpath (not from the agent workspace):

| URI | Content |
|-----|---------|
| `loom://dsl/2.2/spec` | [scenario-dsl-2.2.md](spec/scenario-dsl-2.2.md) |
| `loom://dsl/2.2/schema` | [scenario-dsl-2.2.schema.json](spec/scenario-dsl-2.2.schema.json) |
| `loom://dsl/2.2/skill` | [agent skill](spec/agent-skill/SKILL.md) |
| `loom://diagnostics/codes` | Diagnostic code catalog (JSON) |

### Authoring prompt

- `author_scenario` — YAML/Java boundary and the validate-before-finish loop
  (optional `goal` argument).

### Authoring limits

| Limit | Value |
|-------|--------|
| One YAML document | 2 MiB (core loader limit) |
| Files per `validate_files` / `dry_run` call | 256 |
| Combined bytes per `validate_files` / `dry_run` call | 16 MiB |

Oversize input returns `INPUT_LIMIT` with `isError: true`.

### Authoring vs `loom-validate`

The checks are the same as [Validate scenario YAML](validate.md). Prefer MCP
when the IDE already runs an MCP client and you want structured tool results
without a shell. Prefer `loom-validate` in CI, pre-commit, or when MCP is not
registered. See [When to use CLI vs MCP](spec/agent-skill/SKILL.md#when-to-use-cli-vs-mcp)
in the agent skill.

## Runtime server (`loom-mcp`)

**Purpose:** direction B from [Agents design](design/agents.md) — the scenario
is a tool for an agent that **drives** a dialog. The host supplies the frozen
registry, `ScenarioStore`, engine factory, controllers, and optional seed
allowlist. This module does not create an in-memory store; standalone demos use
`examples/mcp-host` (see that directory’s README when present).

The `loom-mcp` launcher **without** a host prints a message on stderr and exits
with code **2**. Embed the API instead:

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

`sessionId` in tool arguments is the Loom `instanceId` with an `mcp:` prefix
and high entropy. Parallel calls for the same `sessionId` are serialized.
Unknown handles return `SESSION_NOT_FOUND` (no distinction between “missing”
and “not yours”).

### Runtime tools

All tools except `loom_list_scenarios` require `sessionId`.

| Tool | Input | Output |
|------|--------|--------|
| `loom_list_scenarios` | `{}` | `{ scenarios: [{ id, start }], root }` — ids only, no YAML |
| `loom_start_session` | optional `scenarioId`, optional `locale`, optional `seed.session` object | `{ sessionId, screen }` |
| `loom_get_state` | `{ sessionId }` | `{ screen }` |
| `loom_submit` | `{ sessionId }` plus **exactly one** of: `actionId`, `choice: { value }`, `text`, `page` (`first` \| `prev` \| `next` \| `last`) | `{ screen }` or `{ done: true }` |
| `loom_get_history` | `{ sessionId }`, optional `limit` (default 20, max 50) | `{ entries[] }` — brief records, no session context |
| `loom_end_session` | `{ sessionId }` | `{ ended: true }` (idempotent) |

The agent must not send raw `ScenarioAction` values or arbitrary step names.
The server matches the submit payload to the current `screen`, then dispatches
through `InputEvents`. Text when `mode` is not `INPUT` is rejected as
`ACTION_NOT_ALLOWED` before dispatch.

### `screen` shape

Typical fields:

- `sessionId`, `scenarioId`, `stepId`, `done`
- `mode`, `text`, `prompt`
- `input` — choice or pagination metadata when present
- `actions[]` — `{ id, label, kind }`; **`id` is valid only for this screen of this session**
- `notices[]` — user-visible toasts; controller failures appear here, not as stack traces to the agent
- `context` — scalar map for the agent (not full session storage)

Read `loom_get_state` or the last `loom_submit` result, then call
`loom_submit` with an `actionId` (or `choice` / `text` / `page`) taken from
that screen only.

### Runtime resources and prompts

| URI | Content |
|-----|---------|
| `loom://runtime/scenarios` | Scenario id list (no YAML, no session context) |

Prompt: `continue_dialog` — use only ids from the current `screen`.

### Runtime limits (defaults)

The server applies defaults; the host may **narrow** via `LoomMcpLimits` on
`LoomMcpRuntime.builder()`:

| Ceiling | Default |
|---------|---------|
| `loom_submit` text length | 4096 |
| Choice options on one screen | 100 |
| `loom_get_history` limit | 50 |
| Live sessions | 64 |
| Idle timeout | 30 minutes |

Breaches return `INPUT_LIMIT` where applicable.

`seed.session` accepts only keys in the host `seedAllowlist` (empty by default).
Keys starting with `__ui.` are rejected (`SEED_DENIED`).

## Error model

Two layers:

1. **Transport / protocol** — invalid JSON-RPC, unknown method: SDK error.
2. **Tool** — domain outcome the model can act on.

| Situation | Delivery |
|-----------|----------|
| Invalid YAML document | `structuredContent` with `ok: false`, `isError: false`, `issues[]` |
| Tool args fail `inputSchema` | `isError: true` (SDK validation) |
| Path outside `--root` | `isError: true`, code `PATH_DENIED` |
| Document or batch over size limits | `isError: true`, code `INPUT_LIMIT` |
| Unknown / foreign `sessionId` | `isError: true`, code `SESSION_NOT_FOUND` |
| Submit not on current screen | `isError: true`, code `ACTION_NOT_ALLOWED` |
| Bad seed key | `isError: true`, code `SEED_DENIED` |
| Other correctable tool refusal | `isError: true`, code `TOOL_ERROR` |
| Controller failure at runtime | Generic notice in `screen.notices`; no stack trace in the tool result |
| Internal server bug | JSON-RPC internal error; details on stderr only |

Authoring path codes (`PATH_DENIED`, `INPUT_LIMIT`, `TOOL_ERROR`) live in the
MCP authoring package. Runtime codes (`SESSION_NOT_FOUND`, `ACTION_NOT_ALLOWED`,
`SEED_DENIED`, `INPUT_LIMIT`, `TOOL_ERROR`) live in `RuntimeExceptionCodes`.
They are **not** core `DiagnosticCode` values.

YAML validation issues always use core `DiagnosticCode` names in `issues[].code`.

## Security

- **No network port** on stdio servers.
- **Authoring** reads only under `--root`; no execution of host controllers.
- **Runtime** runs real controllers with the **host process** privileges; MCP
  does not add a sandbox.
- Logs must not dump full session context.
- HTTP MCP, authentication, and servlet transport are **out of scope** for this
  module; they belong to a future starter and are not promised for 0.2.0.

## Register in Cursor

Point `mcp.json` at the **authoring** launcher and pass `--root` as the
workspace you edit:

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

Rebuild after code changes (`installDist`). Runtime MCP is registered by the
**host application** that embeds `LoomMcpServer.start` (for example a composite
example under `examples/mcp-host`); it is not a drop-in Cursor server without
that host.

## Related guides

- [Validate scenario YAML](validate.md) — CLI equivalent of authoring checks
- [Agent skill](spec/agent-skill/SKILL.md) — authoring loop and runtime dialog rules
- [API stability](api-stability.md#experimental-mcp-module) — experimental embedding types
- [Architecture](architecture.md) — module layout