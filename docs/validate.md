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

# Validate scenario YAML

`loom-validate` checks DSL 2.2 scenario documents without starting Spring
or loading application controllers. It is a thin CLI over the public
`ScenarioDocuments` facade in `scenario-engine`. JSON output for the
current L0–L2 checks is `ValidationReport.toJson()`.

The `scenario-engine-validate` module is **experimental** and pre-1.0. It
lives in this repository and in CI. It is not part of the Maven Central
0.2.0 aggregation.

Authoring agents should treat this CLI as the verification contract. See
[the agent skill](spec/agent-skill/SKILL.md). YAML syntax is defined in
[Scenario DSL reference](scenario-dsl.md) and
[spec/scenario-dsl-2.2.md](spec/scenario-dsl-2.2.md).

The same checks are available as MCP tools on `loom-mcp-authoring`:
`validate_yaml`, `validate_files`, and `dry_run`. See
[MCP stdio servers](mcp.md) and
[scenario-engine-mcp/README.md](../scenario-engine-mcp/README.md).

## What each level checks

| Level | Who runs it | CLI today |
|-------|-------------|-----------|
| L0 YAML | core facade | always |
| L1 document | core facade | `--level document` and above |
| L2 set, fragments, `REF_SCENARIO` | core facade | `--level set` |
| L3 bindings | validate module | `--bindings` |
| L4 dry-run | validate module | `--dry-run` |

L0–L2 need no Java application classes.

**L0** covers YAML syntax, duplicate keys, loader size / alias / nesting
limits, and a mapping root.

**L1** covers document shape, closed keys, required fields, and local
references: `start`, `next`, and `goto` inside the same scenario. Row ids,
row placement, and fragment expansion against the loaded registry also
run here.

**L2** treats the given files as one set. Duplicate scenario `id` values
and `call` / `scenario` / `details` targets outside that set become
`REF_SCENARIO`. `start` / `next` / `goto` stay local (L1).

`BIND_*` codes need Java controllers or a binding catalog. The facade does
not invent them. `--bindings` checks names against a catalog. Application
bootstrap and hot deploy still check live controllers fail-fast with the
same `DiagnosticCode` names.

**L3** reads a BindingCatalog YAML (`--bindings FILE`). Without a catalog,
`BIND_*` codes are not emitted and the envelope reports `bindings: skipped`.
`--level bindings` requires `--bindings`. The catalog checks names only: it
does not load host classes or scan the classpath. Enum sources stay a
bootstrap check.

**L4** (`--dry-run`) builds a static transition graph of the loaded set and
walks it with in-process stubs: empty loads, empty choice lists, and
`invoke` / `commit` handlers that `stay()`. Host controllers and Spring are
not started. Dry-run runs only after L0–L2 succeed. When the document report
has an `error`, the CLI returns that validation report and leaves
`dryRun` as `null`.

## Build and run

From the repository root:

```bash
./gradlew :scenario-engine-validate:installDist
```

The launcher is
`scenario-engine-validate/build/install/loom-validate/bin/loom-validate`.
The examples below use `loom-validate` for that script.

Java hosts can call the same L0–L2 checks in process:

```java
ValidationReport report = ScenarioDocuments.validate(scenarioPath, fragmentsPath);
String json = report.toJson();
```

`validate(Path, Path)` on one file is document mode. A directory, or
`validate(List<Path>, Path)`, is set mode. Details are in
[Scenario DSL §9.1](scenario-dsl.md#91-collect-all-validation-scenariodocuments).

## CLI usage

```text
loom-validate --scenarios PATH [--scenarios PATH ...]
              [--fragments PATH]
              [--bindings FILE]
              [--level document|set|bindings]
              [--format json|text]
              [--dry-run]
              [--dry-run-from STEP]
              [--dry-run-depth N]
              [--fail-on-warning]
              [--stdin]
              [--source LABEL]
```

| Option | Meaning |
|--------|---------|
| `--scenarios PATH` | Scenario file or directory. Repeat to pass several paths. Required unless `--stdin`. |
| `--fragments PATH` | Fragment file, or a directory of `*.yaml` / `*.yml`. Optional. |
| `--bindings FILE` | BindingCatalog YAML for L3 name checks. |
| `--level document\|set\|bindings` | Force document, set, or bindings mode. See below. |
| `--format json\|text` | Default `json`. |
| `--dry-run` | Run L4 after L0–L2 succeed. |
| `--dry-run-from STEP` | Start the walk at `step` or `scenario.step`. Requires `--dry-run`. |
| `--dry-run-depth N` | Hop limit from the start. Default 64. Requires `--dry-run`. |
| `--fail-on-warning` | Exit 1 when the report has a warning and no error. Default off. |
| `--stdin` | Read one scenario document from standard input. Cannot combine with `--scenarios`. |
| `--source LABEL` | Source label for `--stdin`. Default `<stdin>`. |

A directory `--scenarios` expands to `scenario-*.yaml` and `scenario-*.yml`
in that directory only, with no recursion, matching `ScenarioDocuments`.
Other YAML files in the same directory are ignored.

The CLI does **not** look for a neighbouring `fragments/` directory. Pass
`--fragments` when scenarios reference fragments.

`--stdin` always validates one document (document mode). Load fragments
first with `--fragments` when the pasted YAML uses them.

Unknown flags, a missing `--scenarios` without `--stdin`, combining
`--stdin` with `--scenarios`, or an unreadable input stream are usage
errors: message and usage on stderr, empty stdout, exit code 2.

A missing scenario **file** is a document error (`YAML_SYNTAX`), exit
code 1. The CLI started; the document failed.

## Document mode and set mode

Default level:

- `document` when there is exactly one scenario **file**, or `--stdin`;
- `set` when `--scenarios` is a directory, or more than one path is given.

`--level document` on a directory checks each `scenario-*` file as a
standalone document. Cross-file `call` / `scenario` / `details` targets
are not required to exist in that directory.

`--level set` on a single file enables L2. A `call` whose target id is
not that same file becomes `REF_SCENARIO`.

Cafe `scenario-home.yaml` calls `catalog` and `cart`. Document mode
accepts the file. Set mode on that one file reports the missing ids:

```bash
loom-validate --scenarios examples/cafe/src/main/resources/scenarios/scenario-home.yaml \
  --level document --format json
# exit 0, {"ok":true,"dsl":"2.2","issues":[]}

loom-validate --scenarios examples/cafe/src/main/resources/scenarios/scenario-home.yaml \
  --level set --format json
# exit 1
```

Pretty-printed JSON from that set-mode run:

```json
{
  "ok": false,
  "dsl": "2.2",
  "issues": [
    {
      "code": "REF_SCENARIO",
      "severity": "error",
      "source": "examples/cafe/src/main/resources/scenarios/scenario-home.yaml",
      "pointer": "/steps/welcome/actions/0/row/0/button/action/id",
      "message": "Scenario action references unknown scenario: catalog in scenario=home step=welcome path=steps.welcome.actions[0].row[0].button.action.id",
      "hint": "Use a registered scenario id, or correct the id."
    },
    {
      "code": "REF_SCENARIO",
      "severity": "error",
      "source": "examples/cafe/src/main/resources/scenarios/scenario-home.yaml",
      "pointer": "/steps/welcome/actions/0/row/1/button/action/id",
      "message": "Scenario action references unknown scenario: cart in scenario=home step=welcome path=steps.welcome.actions[0].row[1].button.action.id",
      "hint": "Use a registered scenario id, or correct the id."
    }
  ]
}
```

Validate a scenario **set** by passing the directory (or every file) with
`--level set`.

An empty directory with no `scenario-*` files succeeds. Text output
includes `scenarios: 0`.

## Fragments

Pass the fragment file or directory with `--fragments`. The CLI loads
fragments before scenarios.

- A broken fragment file yields an issue whose `source` is that fragment
  path.
- A scenario reference to an unknown fragment, wrong `arguments` /
  `params`, or a missing `body` / `actions` section is `REF_FRAGMENT`.
- Each fragment file currently stops at the first error in that file.
  Other files in a fragment directory are still loaded. The CLI reports
  what the facade reports.

Without `--fragments`, this corpus scenario fails:

```bash
loom-validate \
  --scenarios scenario-engine/src/test/resources/dsl-corpus/valid/scenario-with-fragment.yaml \
  --format json
# exit 1
```

```json
{
  "ok": false,
  "dsl": "2.2",
  "issues": [
    {
      "code": "REF_FRAGMENT",
      "severity": "error",
      "source": "scenario-engine/src/test/resources/dsl-corpus/valid/scenario-with-fragment.yaml",
      "pointer": "/steps/main/actions/0/fragment",
      "message": "Unknown fragment: nav.cancel",
      "hint": "Use a known fragment name with the declared params, arguments, and section."
    }
  ]
}
```

The same scenario succeeds when the fragment file is passed:

```bash
loom-validate \
  --scenarios scenario-engine/src/test/resources/dsl-corpus/valid/scenario-with-fragment.yaml \
  --fragments scenario-engine/src/test/resources/dsl-corpus/valid/nav.fragment.yaml \
  --format json
# exit 0, {"ok":true,"dsl":"2.2","issues":[]}
```

A document whose root is `fragments:` is a fragment file. Pass it with
`--fragments`, not `--scenarios`.

## Exit codes

| Code | When |
|------|------|
| 0 | No `error` issue. Warnings are allowed. |
| 1 | At least one `error`, or `--fail-on-warning` and at least one warning. |
| 2 | Usage or startup failure: bad arguments, unreadable stdin, CLI could not start the check. |

`ok` in the report is `false` only when at least one issue has severity
`error`. Warnings do not change `ok`. Without `--fail-on-warning`, a
warnings-only report still exits 0.

## JSON and text output

Default `--format json` for L0–L2 without `--bindings` or `--dry-run`
writes compact JSON equal to `ValidationReport.toJson()`: fields `ok`,
`dsl`, and `issues`. Each issue has `code`, `severity`, `source`,
`pointer`, `message`, and `hint`. Issues sort by `source`, then
`pointer`, then `code`. The CLI writes no trailing newline after JSON.

When `--bindings` or `--dry-run` is present, JSON is an envelope:
`ok`, `dsl`, `level`, `bindings` (`checked` or `skipped`), `issues`,
and `dryRun`. `dryRun` is `null` when L4 was not requested or when
document errors skipped the graph. After a successful walk it is:

```json
{
  "reachable": ["home.welcome"],
  "unreachable": ["home.orphan"],
  "handlerEdges": [
    {"from": "home.welcome", "kind": "invoke", "name": "refresh"}
  ],
  "truncated": false
}
```

Step ids in `reachable` and `unreachable` are `scenarioId.stepId`.
`handlerEdges` lists YAML `invoke` and `commit` names; the handler
decides the next step, so those edges do not mark a destination
reachable. Unreachable steps stay in `dryRun.unreachable`. They are
not core `DiagnosticCode` values and they do not appear in `issues`.

`--format text` prints one block per issue, then `scenarios`, `ok`,
`dsl`, and issue counts. L3 adds `bindings:`. L4 adds a short
`dry-run:` summary and, when needed, an `unreachable:` line. Locale is
English, matching core `message` and `hint` strings.

### Successful set (cafe)

```bash
loom-validate --scenarios examples/cafe/src/main/resources/scenarios --format json
# exit 0
```

```json
{"ok":true,"dsl":"2.2","issues":[]}
```

```bash
loom-validate --scenarios examples/cafe/src/main/resources/scenarios --format text
# exit 0
```

```text
scenarios: 6
ok: true
dsl: 2.2
issues: 0 errors, 0 warnings
```

A directory defaults to set mode, so `--level set` is optional here.

### Unknown field (`count` on an action)

```bash
loom-validate \
  --scenarios scenario-engine/src/test/resources/dsl-corpus/invalid/count-on-action.yaml \
  --format json
# exit 1
```

Pretty-printed from that run:

```json
{
  "ok": false,
  "dsl": "2.2",
  "issues": [
    {
      "code": "YAML_UNKNOWN_FIELD",
      "severity": "error",
      "source": "scenario-engine/src/test/resources/dsl-corpus/invalid/count-on-action.yaml",
      "pointer": "/steps/main/actions/0/row/0/button/action",
      "message": "scenario-engine/src/test/resources/dsl-corpus/invalid/count-on-action.yaml: steps.main.actions[0].row[0].button.action has unknown field: count",
      "hint": "Remove the unknown field and use only keys defined by DSL 2.2."
    }
  ]
}
```

Text from the same file:

```text
error YAML_UNKNOWN_FIELD scenario-engine/src/test/resources/dsl-corpus/invalid/count-on-action.yaml /steps/main/actions/0/row/0/button/action
  scenario-engine/src/test/resources/dsl-corpus/invalid/count-on-action.yaml: steps.main.actions[0].row[0].button.action has unknown field: count
  Remove the unknown field and use only keys defined by DSL 2.2.
scenarios: 1
ok: false
dsl: 2.2
issues: 1 error, 0 warnings
```

Fix every `error` using `code`, `pointer`, and `hint`, then run the CLI
again until `ok` is `true`.

### Standard input

```bash
printf '%s\n' 'id: demo' 'start: main' 'steps:' '  main:' '    body: []' \
  | loom-validate --stdin --source paste.yaml --format json
# exit 0, {"ok":true,"dsl":"2.2","issues":[]}
```

## Diagnostic codes (L0–L2)

| Code | Typical cause |
|------|----------------|
| `YAML_SYNTAX` | Parse failure, or scenario path not found |
| `YAML_DUPLICATE_KEY` | Repeated mapping key |
| `YAML_LIMIT` | Document over 2 MiB, alias, or nesting limit |
| `YAML_ROOT` | Root missing, empty, or not a mapping |
| `YAML_UNKNOWN_FIELD` | Closed mapping has a key DSL 2.2 does not define |
| `YAML_TYPE` | Wrong YAML type or format |
| `YAML_REQUIRED` | Required key missing |
| `YAML_SHAPE` | Node is not one of the allowed shapes |
| `YAML_FORBIDDEN_READ` | Document reads `error.message` |
| `REF_START` | `start` is not a key of `steps` |
| `REF_STEP` | `next` or `goto` names a missing step |
| `REF_SCENARIO` | Set-mode `call` / `scenario` / `details` target missing, or duplicate id |
| `REF_FRAGMENT` | Unknown fragment, params, arguments, or section |
| `ROW_ID_DUPLICATE` | Two rows share an id |
| `ROW_SHAPE` | Placement, alone-in-row, toast/poll limits |

`BIND_*` codes appear at bootstrap and from `--bindings`. Dry-run does
not add diagnostic codes.

## Dry-run (L4)

`--dry-run` walks the static graph of `goto`, `next`, `call`,
`scenario`, `details`, `exit`, and `cancel`. The default start is the
root scenario `start` (`home` when that id is in the set, otherwise the
first loaded scenario). `--dry-run-from` accepts a unique step id,
`scenario.step`, or `scenario/step`. `--dry-run-depth` defaults to 64,
the same bound as the engine transition chain. When the walk stops at
that limit, `truncated` is `true`.

Cafe YAML never names `checkout` from another scenario: `cart` enters
it through `invoke: go-checkout`, and `confirm` enters `done` through
`invoke: place-order`. A dry-run of the cafe set therefore reports
`checkout.note`, `checkout.confirm`, and `checkout.done` as
unreachable. That is expected for a static walk.

```bash
loom-validate --scenarios examples/cafe/src/main/resources/scenarios \
  --dry-run --format json
```

Combine L3 and L4 with `--bindings examples/cafe/bindings.yaml --dry-run`.

## Pre-commit and CI

Build the distribution once, then fail the hook or job on a non-zero
exit:

```bash
./gradlew :scenario-engine-validate:installDist

scenario-engine-validate/build/install/loom-validate/bin/loom-validate \
  --scenarios src/main/resources/scenarios \
  --fragments src/main/resources/fragments \
  --level set \
  --format text
```

Omit `--fragments` when the project has no fragment files. Use
`--fail-on-warning` when warnings should fail the job.

Example GitHub Actions steps after checkout and JDK 21:

```yaml
- name: Install loom-validate
  run: ./gradlew :scenario-engine-validate:installDist
- name: Validate scenario YAML
  run: >
    scenario-engine-validate/build/install/loom-validate/bin/loom-validate
    --scenarios src/main/resources/scenarios
    --level set
    --format json
```

This repository’s CI already builds and tests `:scenario-engine-validate`
as part of `./gradlew build`. Host projects that consume Loom from source
can run the same `installDist` task from a composite build.

JSON is the format for agents and scripts. Text is convenient in a
terminal or a pre-commit log.

## Authoring MCP tools

`loom-mcp-authoring` is the stdio MCP entrypoint in `scenario-engine-mcp`.
It is experimental, uses the legacy SDK 2.2 handshake, and does not open
an HTTP port. Build it with `./gradlew :scenario-engine-mcp:installDist`.

| Tool | Same checks as |
|------|----------------|
| `validate_yaml` | `ScenarioDocuments.validateYaml` / `loom-validate --stdin` |
| `validate_files` | `loom-validate --scenarios`; optional `bindings` is L3 |
| `dry_run` | `loom-validate --dry-run` |
| `list_diagnostic_codes` | `DiagnosticCode` catalog |
| `get_dsl_spec` / `get_dsl_schema` | packaged `docs/spec` files |

`validate_yaml` and `validate_files` without `bindings` put the facade
report in `structuredContent` (`ok`, `dsl`, `issues`). With `bindings`,
or from `dry_run`, `structuredContent` is the CLI envelope (`level`,
`bindings`, `issues`, `dryRun`). A document error keeps `isError: false`.

Pass `--root DIR` so the server reads files only under that directory.
Cursor registration is in the
[module README](../scenario-engine-mcp/README.md).

## Related guides

- [Agent skill](spec/agent-skill/SKILL.md)
- [Scenario DSL reference](scenario-dsl.md)
- [Architecture](architecture.md)
- [API stability](api-stability.md)
