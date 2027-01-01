# Agent authoring benchmark

Offline benchmark for **direction A** in [docs/design/agents.md](../../docs/design/agents.md): short natural-language tasks, recorded agent YAML attempts (including realistic mistakes and fixes), and golden expectations checked by `ScenarioDocuments` and `loom-validate`. CI runs this example with **no network and no LLM**.

## Layout

```text
tasks/           Briefs shown to a human or live agent (not executed in CI)
golden/          Reference YAML that must validate cleanly (document level)
recorded/          Per-task folders with task.yaml + YAML attempts
src/main/...      Harness runner (AgentAuthoringHarnessMain)
src/test/...      JUnit wrapper used in CI
```

Each folder under `recorded/<task-id>/` contains:

- `task.yaml` — validation level (`document` or `set`), optional default `fragments`, and an ordered `attempts` list (fix-loop sequence).
- YAML files or `scenario-*.yaml` directories referenced from `attempts`.

### `task.yaml` attempt fields

| Field | Meaning |
|-------|---------|
| `id` | Stable label for the attempt |
| `scenario` | Single YAML file (document level) |
| `scenariosDir` | Directory of `scenario-*.yaml` files (set level) |
| `fragments` | Optional fragments file/dir for this attempt only |
| `expectOk` | Expected `ValidationReport.ok()` |
| `codes` | Diagnostic codes that must appear at least once when `expectOk` is false |

The last attempt in each task must have `expectOk: true` (converged fix-loop).

## Run locally

From the repository root (after `./gradlew :scenario-engine-validate:installDist` is satisfied via a normal build):

```bash
cd examples/agent-authoring
../../gradlew build
../../gradlew run
```

`build` runs the JUnit benchmark. `run` executes the same checks from `AgentAuthoringHarnessMain`.

To validate a single scenario the way the agent skill recommends:

```bash
../../scenario-engine-validate/build/install/loom-validate/bin/loom-validate \
  --scenarios recorded/01-minimal-greeting/attempt-2-fixed.yaml \
  --format json
```

## Add a new recorded attempt

1. Add or extend a brief under `tasks/`.
2. Create `recorded/<task-id>/task.yaml` if needed.
3. Save the agent YAML under that folder (`attempt-N.yaml` or a `scenario-*.yaml` directory).
4. Append an `attempts` entry with `expectOk`, required `codes`, and paths.
5. If the final solution is a good reference, mirror it under `golden/`.
6. Run `../../gradlew build` in this directory.

## Record a live agent run later (manual only)

CI never calls a model. To capture a new session locally:

1. Give the model the matching file from `tasks/` and the DSL 2.2 skill (`docs/spec/agent-skill/SKILL.md`).
2. After each draft, run `loom-validate` (or `ScenarioDocuments.validateYaml`) and save the YAML plus the JSON report.
3. Copy the YAML into `recorded/<task-id>/` as the next `attempt-N.yaml`.
4. Fill in `expectOk` and `codes` from the report (`code` fields in `issues`).
5. When `ok` is true, add the final YAML to `golden/` and ensure `task.yaml` ends with `expectOk: true`.

Optional: wire a small script that writes `attempt-N.yaml` from clipboard stdin; keep it outside CI if it shells out to a hosted agent.

## CI

The root workflow builds this example after `quickstart` and `cafe`. Only the composite Gradle build and local `ScenarioDocuments` / `loom-validate` are used.