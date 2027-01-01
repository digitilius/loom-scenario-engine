# MCP host example

Small, **hand-wired** Java application (no Spring) that embeds the experimental
`scenario-engine-mcp` runtime server on **stdio**. It loads two DSL 2.2 scenarios from the
classpath (`home`, `snack`), uses an **in-memory session store** (only appropriate in this
example), wires controllers and the engine factory, and exposes the `loom_*` MCP tools to
agents such as Cursor.

Stdout carries JSON-RPC only; log lines go to **stderr**.

## What it does

| Piece | Role |
|-------|------|
| `McpHostRuntime` | Loads YAML, builds `LoomMcpRuntime` (registry, store, engines, controllers) |
| `McpHostMain` | Calls `LoomMcpServer.start(runtime, stdin, stdout)` and blocks until the client disconnects |
| `src/main/resources/scenarios/` | Demo scenario documents (`scenario-home.yaml`, `scenario-snack.yaml`) |

Runtime tools (see `scenario-engine-mcp` README): `loom_list_scenarios`, `loom_start_session`,
`loom_get_state`, `loom_submit`, `loom_get_history`, `loom_end_session`.

## Build and run

From this directory, with composite `includeBuild('../..')` so the local Loom modules are
substituted (no `publishToMavenLocal` required):

```bash
../../gradlew installDist
build/install/mcp-host/bin/mcp-host
```

The process waits for a stdio MCP client. Stop the client or close its end of the pipe to exit.

Run unit/smoke tests (official MCP SDK client, in-process pipes and the `installDist` launcher):

```bash
../../gradlew test
```

## Cursor `mcp.json` example

Use the absolute path to the `mcp-host` launcher after `installDist`:

```json
{
  "mcpServers": {
    "loom-runtime": {
      "command": "/path/to/loom-scenario-engine/examples/mcp-host/build/install/mcp-host/bin/mcp-host",
      "args": []
    }
  }
}
```

Authoring tools (`validate_yaml`, spec, schema) live in **`loom-mcp-authoring`** from the
`scenario-engine-mcp` module, not in this host.

## Sample agent dialog

A typical tool sequence for the demo `home` scenario:

1. **`loom_list_scenarios`** `{}`  
   → `root: home`, scenarios include `home` and `snack`.

2. **`loom_start_session`** `{ "scenarioId": "home" }`  
   → `sessionId` (prefixed `mcp:`) and `screen` with menu actions (`Ask`, `Pick`, `Snacks`, `Leave`).

3. **`loom_submit`** `{ "sessionId": "<id>", "actionId": "<Ask id from screen.actions>" }`  
   → `screen.mode` becomes `INPUT` on step `ask`.

4. **`loom_submit`** `{ "sessionId": "<id>", "text": "Alex" }`  
   → advances to `done`.

5. **`loom_get_history`** `{ "sessionId": "<id>", "limit": 10 }`  
   → brief step history without full session context.

6. **`loom_end_session`** `{ "sessionId": "<id>" }`  
   → `{ "ended": true }` (safe to call twice).

The agent must use **action ids from the current `screen`**, not raw DSL step names or button labels.

## CI

The root GitHub Actions workflow builds this example and runs `McpHostSmokeTest`, which drives
the server with the MCP SDK over in-process pipes and via the `installDist` script (no live IDE
client).