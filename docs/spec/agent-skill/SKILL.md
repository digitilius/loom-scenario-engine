---
name: loom-scenario-dsl
description: Use when writing or editing Loom Scenario Engine YAML descriptors (scenarios/*.yaml, fragments/*.yaml) or Java @ScenarioController / @ScenarioLoad / @ChoiceSource classes under DSL 2.2. Covers the YAML/Java boundary, key cheat-sheet, canonical patterns, and loom-validate or authoring MCP verification.
---

# Loom Scenario DSL 2.2

The accepted contract is **DSL 2.2**. Details live in `docs/spec/`:
[scenario-dsl-2.2.md](../scenario-dsl-2.2.md) (cited as §N),
[scenario-dsl-2.2.schema.json](../scenario-dsl-2.2.schema.json) (reference
schema), and [controller-api-2.1.md](../controller-api-2.1.md) (Java API:
annotations, handler signatures, results, loaders, commit handlers, errors).
The controller-api filename still says 2.1; the Java API on `main` is
2.2-compatible. Public English guides:
[scenario-dsl.md](../../scenario-dsl.md),
[controllers.md](../../controllers.md),
[validate.md](../../validate.md),
[mcp.md](../../mcp.md).

JSON Schema is a reference. The authority for whether YAML is accepted is
`ScenarioDocuments`, `loom-validate`, and the authoring MCP tools
`validate_yaml` / `validate_files`.

## Hard rules (the boundary, §1)

1. **YAML declares structure and bindings only:** steps, rows, items, inputs, static edges (`next`, `goto`), and the names of actions, loaders, choice providers, enums, and message keys.
2. **YAML may only test presence:** `visibleWhen: { filled: k }`, `visibleWhen: { empty: k }`, `field.hideWhenEmpty`, and the filled-input skip. Never compare, branch on, compute, or write values in YAML.
3. **Every decision is made in Java:** branching by value → a handler returns `gotoStep(...)`; state changes → result writes (`set`, `setStep`, `setScenario`, `setSession`, `unset`); value-based visibility → `VisibilityPatch` or a presence key.
4. **Loaders (`@ScenarioLoad`) are read-only.** No domain or session writes, and the result must not depend on how many times they are called.
5. **User-facing errors are toasts.** Return `ctx.fail("...")` or throw; there is no error key in the context.
6. **Every mapping is closed.** Unknown keys are load errors. Do not invent keys; check the spec or the schema.
7. **Quote identifiers YAML would retype** (`"yes"`, `"no"`, `"on"`, numbers, `"2026-01-01"`, §2.6), and any `{…}` value inside a flow mapping (`textKeyPattern: "x.{lower}"`). Bare `yes:`/`no:` keys are allowed only under `field.boolean` (§2.6.1).
8. **Context keys are flat strings.** `a.b` is one key, not a path.

## Rejected constructs (§17)

DSL 2.2 rejects these forms. Use the replacement.

| Construct | Replacement |
|-----------|-------------|
| step `nextBy` | `input.commit` handler returning `gotoStep` |
| action `type: set` | `type: invoke`, handler returning `stay()` with a patch |
| step `clear` | `@OnStepEnter` returning `stay()` with a patch |
| `visibleWhen` `eq` / `neq` / `isTrue` / `isFalse` | `__ui.visible.<id>` via `VisibilityPatch`, or a presence key |
| `visibleWhen.key` | `{ filled: <key> }` / `{ empty: <key> }` |
| `visible` together with `visibleWhen` | keep one of them |
| `text` item in an action row | put text in the body |
| `count` on an action | `load` overlay + button `textKey` + `args` |
| `details.globalTarget` | `details.as` |
| `load` mapping | `load: <name>` |
| `button.command` | `button.action` |

## Cheat-sheet

```text
root (scenario):  id*, start*, steps*{<stepId>: step}, header[], resumable
root (fragments): fragments*{<name>: {params[], body[] | actions[]}}
step:             body*[] (may be []), actions[], input, next, call{type: scenario, id, header{inherit}, in[]},
                  load "<name>", image{classpath}, query
entry (body/actions/header): exactly one of  row | fragment{name, arguments{}, id, visible} | image (header only)
row:              [items]  or  {items*, id, visible | visibleWhen}
visibleWhen:      {filled: key} | {empty: key}           (exactly one)
body/header items: text, message, field, markdown, quote, pre, separator;  body only: poll, quiz, toast
actions items:    button{text|textKey, args, action*, id, visible | visibleWhen}   (buttons only; text here = load error)
alone in row:     separator, poll, quiz, quote, pre
message:          "<key>" | {text|textKey, args[], format}
args[]:           {ref: key, format: number|date|datetime|time} | {literal: scalar}
format:           bold|italic|underline|strikethrough|spoiler|code  or list (code alone); text/message/prompt only
field:            {source*, label|labelKey, args, showLabel, hideWhenEmpty, boolean{yes,no}, valueStyle plain|bold|code|quote}
action.type:      goto{step} | scenario{id, header, in[]} | invoke{name, argument, toast, sticker} | exit | cancel   (no count)
toast (invoke):   "<key>" | {type info|success|warning|error, message|messageKey, channel inline|bubble|callback, ttl, persist}
input:            {type*, target, source, prompt, default, validation, emptyState, pagination, details, commit}
details:          "<scenarioId>" | {scenario*, as, in[], header{inherit}}   (no globalTarget)
input.type:       text|number|date|time|date_time|choice|boolean|none
choice source:    "<providerId>" | {enum: FQCN, values[], textKeyPattern} | {options: [{value, text|textKey}]}
pagination:       {page*, pageSizeKey, first*, prev*, next*, last*, inactiveLabel}
validation:       text{minLength,maxLength} number{min,max} date{minDate,maxDate: "today"|"+7d"}
```

`loom-validate` (L0–L2) checks YAML syntax, closed keys, `start` / `next` /
`goto`, fragment `arguments` = `params`, unique row ids, poll/quiz/toast
limits, and, in set mode, `call` / `scenario` / `details` targets.
Bootstrap still resolves `load` / `commit` / `invoke` / `source` to Java.

## Java API

Distilled from [controller-api-2.1.md](../controller-api-2.1.md) (cited as
API §N). Open it only for exact error texts and edge cases. The engine on
`main` implements the DSL 2.2 Java surface described here.

```java
@ScenarioController(id = "edit-task")                       // == YAML root id; is a Spring @Component
@ScenarioDescriptor("classpath:/scenarios/task/scenario-edit-task.yaml")
public class EditTaskController {
  @OnStepEnter("menu") ControllerResult onMenu(ControllerContext ctx) { return ctx.stay(); }  // one-time init
  @OnStepExit("menu")  ControllerResult onLeave(ScenarioContext c) { return ControllerResult.stay(); } // fail() vetoes
  @Action("save")      ControllerResult save(ControllerContext ctx, ActionInvocation a) { return ctx.stay(); }
}
```

### Annotations

| Annotation | Where | Allowed signature / rule |
|------------|-------|--------------------------|
| `@ScenarioController(id = "…")` | Controller class | `id` equals YAML `id`; needs `@ScenarioDescriptor` |
| `@ScenarioController(generic = true)` | Controller class | At most one; no descriptor; fallback handlers for every scenario |
| `@ScenarioDescriptor("classpath:…")` | Non-generic controller | `value` or `path` |
| `@OnStepEnter("step")`, `@OnStepExit("step")` | Controller method | Params from the binding table except `ActionInvocation`; returns `ControllerResult`, `CallBuilder`, or `void`. Step id must exist in the scenario YAML |
| `@Action("name")` | Controller method | Params from the binding table; returns `ControllerResult`, `CallBuilder`, or `void`. Action id is not checked against YAML |
| `@OnReturn(step = "…", from = "child")` | Controller method | `ReturnContext`: `from()`, `outcome()` COMPLETED/EXITED, `data()`; same reads and factories as `ControllerContext`. Empty `step` or `from` matches anything |
| `@Action("name")` as commit handler | Controller method | As above, plus exactly one value parameter (commit table) |
| `@ScenarioLoad("name")` | Method declared on any bean class | `Map<String, Object> m(LoaderContext ctx)`: exactly one parameter; render-time overlay, memoized per dispatch |
| `@ChoiceSource("id")` | Bean class implementing `ChoiceProvider` | `List<ChoiceOption> getOptions(ChoiceProviderContext)`; optional `long count(ChoiceProviderContext)` |

Duplicate keys fail bootstrap: the same step or action twice in one controller, a `load` name, or a `source` id. A typo in `@Action` means the handler never runs. Handlers are found on superclasses and interface `default` methods; loaders are not.

### Handler parameters

Any subset, any order, each type at most once. Any other type fails bootstrap. A `void` or `null` return means `stay()`.

| Type | Value |
|------|-------|
| `ControllerContext` | Ids, action, reads, result factories |
| `ScenarioContext` | Read-only `get(key)` / `getString(key)` |
| `ActionInvocation` | `name()`, `argument()`; `@Action` only |
| `ScenarioAdapterContext` | `renderContext()`, `runtimeContext()` |

### Results and hooks

| Kind (factory) | `@OnStepEnter` | `@OnStepExit` | `@Action` via `invoke` | `@Action` via `commit` |
|----------------|----------------|---------------|------------------------|------------------------|
| `stay()` | Patches applied, step renders | Patches applied, leave continues | Patches applied, re-render | Patches applied, then `next` |
| `gotoStep(id)`, `call(id)`, `complete()` / `complete(map)`, `exit()` | Applied before render | **Ignored**: never navigate here | Applied | Applied; `next` not followed |
| `fail(msg)` | Child frame returns to caller; root stays | Vetoes the leave (also `cancel`) | User stays | User stays |

- `set`, `setStep`, `setScenario`, `setSession`, `unset`, `withToast`, `withSticker` return a new result and are no-ops on `FAIL` (a failure shows exactly one toast). `withLocal` / `withGlobal` are removed; use `setScenario` / `setSession`.
- `ctx.call(id)` returns `CallBuilder`, not `ControllerResult`. `with(k, v)` / `with(map)` seed the child's `scenario` scope; `toResult()` builds the result. A method declared `ControllerResult` must call `toResult()`. The dispatcher does that when the method is declared `CallBuilder`.
- `step` / `scenario` writes on `complete` / `exit` throw `ScenarioRuntimeException`; return data only via `complete(map)`.
- Feedback is emitted only after a successful `invoke`. A result toast overrides the YAML `toast`.
- `fail(msg, cause)` exists only as `ControllerResult.fail`.

### ControllerContext

`scenarioId()`, `stepId()`, `action()` (`null` in enter/exit hooks), `actionArgument()`, `get(key)`, `getString(key)`, `get(ContextKey)`, `isFilled(key)`, `scenarioContext()`, `step()` / `scenario()` / `session()`, `adapterContext()`, and the factories `stay()`, `gotoStep(id)`, `complete()`, `complete(map)`, `exit()`, `fail(msg)`. `call(id)` returns `CallBuilder` (see above). Reads go `step → scenario → session`; a blank or present `null` in a nearer scope hides a farther value. Contexts are immutable: change state only through results.

### Context scopes

The engine stores `step`, `scenario`, and `session`. `ContextKey.step` / `scenario` / `session` declare a name, type, and scope. Use `setSession` / `setScenario` / `setStep` for writes. YAML `details.globalTarget` is rejected at load; use `details.as`. `@ScenarioController(returns = {...})` is enforced on `complete(data)` (empty `{}` or `generic = true` keeps an open contract).

Model of spec §14 (see spec §14 and [scenario-dsl.md](../../scenario-dsl.md)):

- **`step`**: the current screen. From entering the step until leaving it; survives a call and the return. Tab, filter, page key, `__ui.visible.*`.
- **`scenario`**: the frame (one pass). Input values, drafts, the current object received via `in` / `as`. Default for `set` on a new key.
- **`session`**: user, role, family, settings. Never the current object (`task.id`) or drafts.
- **overlay**: `load` output and `<page>.current` / `.total`; render only, never persisted.
- **Reads:** render: overlay → step → scenario → session; handlers, loaders, mode, skip, prefill, `in`: step → scenario → session. One first-*contains* rule for values and "filled" checks; a blank nearer value hides a farther one (`unset` to expose it).
- **Writes:** `set` updates where the key exists, else the declared scope, else `scenario`. `gotoStep(x).setStep(..)` lands in step `x`. Declare shared keys as `static final ContextKey.step/scenario/session(name, Type.class)` fields in any class under the app's scan packages (found by scanning, no annotation; a name with conflicting scope/type fails startup; optional now, mandatory by 1.0); values are typed and must be simple (String, numbers, Boolean, java.time, enum, List/Map).
- **Into a child (call activity):** the child starts empty and does not see the caller's step/scenario. Pass data with YAML `in: [keys]` (call, `scenario` action, `details`), `details.as: <key>` for the selected value, or `ctx.call(id).with(k, v)`. `header.inherit` copies nothing; header rows read the ancestor frame.
- **Back:** only `complete(map)`; `exit()` returns nothing; optional `@ScenarioController(returns = {...})`. The calling step resumes: no `@OnStepEnter`, no re-call, step scope intact; a call fires no `@OnStepExit`. `@OnReturn` decides; otherwise: pure call step (empty body) + `next` → data `set`, follow `next`; pure without `next` → parent completes with the data; `EXITED` from a pure call step → parent exits too; any other step → data `set`, re-render.
- **Persistence:** typed `ContextCodec`; `step` and `scenario` per frame plus `session`, saved after every event.

### Loaders

- `LoaderContext(scenarioId, stepId, context, adapter)` where `context` is read-only `step → scenario → session`. Return a `Map`; `null` means empty. The loader runs on each render (memoized per dispatch); the result is a non-persisted overlay invisible to handlers. Keys equal to `input.target`, `<target>.entities`, or starting with `__ui.` are dropped. Loader failure shows the generic error toast. Inherited header rows read their ancestor's overlay; the ancestor's loader may run again while a child renders.
- Write loaders that are pure and idempotent, returning display keys only. Handlers must never depend on loader keys. Keep view parameters (tab, filter, page) in context keys written by handlers.

### Commit value parameter

| `input.type` | Parameter | `input.type` | Parameter |
|--------------|-----------|--------------|-----------|
| `text` | `String` (trimmed) | `time` | `LocalTime` |
| `number` | `Long` | `date_time` / `datetime` | `LocalDateTime` |
| `date` | `LocalDate` | `choice` | `String` (option value); the enum type for `source.enum` |
| `boolean` | `Boolean` | | |

- Exactly one value parameter, plus any binding-table types. Bootstrap and hot deploy reject a missing, extra or mistyped value parameter, and a value-parameter action used by `invoke`. The engine does not write `target`. The handler gets only the value, never text entities.

### Errors

| Source | Effect |
|--------|--------|
| `fail(msg)` | Error toast with `msg` as literal text (not a message key) |
| Handler exception | Generic toast (`scenario.error.generic`); cause via `ScenarioDiagnostics.onFailure` |
| `Error` / inaccessible handler | Propagates |
| Unknown action | Generic toast; not shown to the user |

Use `fail(msg)` with a user-safe message for expected business errors. Throw only for bugs, and never put exception text into `msg`. The engine does not write `error.message`. Localise `scenario.error.generic` in the host message source (fallback `Something went wrong. Please try again.`).

### Gotchas (current engine)

- **Session initializer SPI** (`SessionInitializer` in API §7.5) is not on the engine yet; seed `session` in `@OnStepEnter` or the host store.
- **Loaders on superclasses or interfaces are not found**, which gives `Load not found`. Annotate the concrete class.
- Commit-result toast/sticker is applied as for `invoke`. Enter-hook feedback is still dropped; confirm via the next step's text instead.
- **A `ChoiceProvider` behind a Spring proxy** (`@Transactional`, AOP) may break bootstrap with an NPE, because `@ChoiceSource` is not `@Inherited`. Keep providers unproxied and delegate to a transactional service.
- Hot deploy runs the same checks as startup, including `load` / `commit` names and commit handler signatures.
- **Navigation from `@OnStepExit` is ignored.**
- **Legacy `name: op:arg` resolves `@Action("op")`.** Always use `name` + `argument`.
- **`count: true` and `Countable` are removed in DSL 2.2** (`<path> has unknown field: count`). Use the counter pattern below.

## Canonical patterns

### Screen

```yaml
id: task-card
start: view
header: [ { image: { classpath: images/tasks-banner.png } } ]
steps:
  view:
    body:
      - row: [ { message: { textKey: task.card.title, format: bold, args: [ { ref: task.number } ] } } ]
      - row: [ { field: { source: task.title, labelKey: label.title, valueStyle: bold } } ]
      - row: [ { field: { source: task.description, labelKey: label.details, valueStyle: quote, hideWhenEmpty: true } } ]
    actions:
      - row:
          - button: { textKey: task.edit, action: { type: scenario, id: edit-task, header: { inherit: true } } }
          - button: { textKey: nav.back, action: { type: exit } }
```

### Input with buffered commit and a typed parameter

```yaml
id: edit-task
start: menu
steps:
  menu:
    body: []
    actions:
      - row:
          - button: { textKey: label.title, action: { type: goto, step: edit-title } }
  edit-title:
    next: menu
    body:
      - row: [ { message: { textKey: task.edit.enter_title, format: [bold, italic] } } ]
    input:
      type: text
      target: task.title        # the real key: source of the prefill value
      commit: apply-title
      validation: { maxLength: 120 }
```

```java
@Action("apply-title")
ControllerResult applyTitle(ControllerContext ctx, String value) {  // text/choice->String, number->Long,
  Task t = tasks.rename(ctx.getString("task.id"), value);           // date->LocalDate, time->LocalTime,
  return ctx.stay().set("task.title", t.title());                  // date_time->LocalDateTime, boolean->Boolean
}                                                                   // stay() + next -> goes to menu
```

Rules: the engine does not write `target`, so patch the value yourself if anything reads it later. `target` is required. No `commit` with `details` or `type: none`. Never reference a value-parameter action from `invoke`.

### Branch by value

```yaml
id: create-recurring
start: schedule
steps:
  schedule:
    body: []
    input:
      type: choice
      target: recurring.preset
      source: { enum: com.example.RecurrencePreset, values: [DAILY, WEEKLY], textKeyPattern: "recurrence.preset.{lower}" }
      commit: apply-preset
  weekly-pattern: { body: [] }
  start-time: { body: [] }
```

```java
@Action("apply-preset")
ControllerResult applyPreset(ControllerContext ctx, String value) {
  String next = "WEEKLY".equals(value) ? "weekly-pattern" : "start-time";
  return ctx.gotoStep(next).set("recurring.preset", value);
}
```

### Load provider, tabs, counters, and paging

```yaml
id: wishes
start: list
steps:
  list:
    load: wishesList
    body: [ { row: [ { field: { source: wishes.viewHeader, showLabel: false } } ] } ]
    input:
      type: choice
      target: wish.id
      source: actor-wishes
      details: { scenario: wish-details, as: wish.id }
      pagination: { page: wishes.page, first: nav.first_page, prev: nav.prev_page, next: nav.next_page, last: nav.last_page }
      emptyState: { textKey: wishes.empty }
    actions:
      - row:
          - button:
              textKey: wishes.tab.claimable
              args: [ { ref: wishes.claimable.count } ]
              action: { type: invoke, name: wishes-view, argument: claimable }
          - button:
              textKey: wishes.tab.history
              args: [ { ref: wishes.history.count } ]
              action: { type: invoke, name: wishes-view, argument: history }
```

```java
@ScenarioLoad("wishesList")                        // read-only; called on every render
Map<String, Object> wishesList(LoaderContext ctx) {
  String mode = Objects.requireNonNullElse(ctx.context().getString("wishes.viewMode"), "claimable");  // tab: step
  return Map.of("wishes.viewHeader", header(mode), "wishes.claimable.count", counts.claimable(), "wishes.history.count", counts.history());
}
@Action("wishes-view")                             // tab switch = invoke -> stay() with patch
ControllerResult view(ControllerContext ctx) {
  return ctx.stay().setStep("wishes.viewMode", ctx.actionArgument()).set("wishes.page", 0);  // page is in step
}
```

**Counters** (buttons and fields) have one form: the loader returns the number, a button shows it with `textKey` + `args: [ { ref: <key> } ]`, a field with `source: <key>`. The overlay is visible to rendering only, so handlers load what they need. Overlay keys `target`, `<target>.entities`, and `__ui.*` are dropped. One-time init (defaults, the initial page) goes in `@OnStepEnter`. There is no reload API.

### Visibility

```yaml
id: task-details
start: view
header:
  - row: { visibleWhen: { filled: task.numberText }, items: [ { message: { textKey: task.details.header, args: [ { ref: task.numberText } ] } } ] }
  - row: { visibleWhen: { empty: task.numberText }, items: [ { message: task.details.header.fallback } ] }
steps:
  view:
    body: []
    actions:
      - row: { id: pause-row, visible: false, items: [ { button: { textKey: task.pause, action: { type: invoke, name: pause } } } ] }
      - row: { id: resume-row, visible: false, items: [ { button: { textKey: task.resume, action: { type: invoke, name: resume } } } ] }
```

```java
@OnStepEnter("view")   // value-based visibility is decided in Java
ControllerResult onView(ControllerContext ctx) {
  boolean active = "ACTIVE".equals(ctx.getString("task.status"));
  Map<String, Object> vis = new HashMap<>(VisibilityPatch.visible("pause-row", active));
  vis.putAll(VisibilityPatch.visible("resume-row", !active));
  return ctx.stay().setStep(vis);
}
```

Precedence: `__ui.visible.<id>` > `visibleWhen` > `visible`. Declaring both `visible` and `visibleWhen` on one element is a load error; the parser rejects it.

### Toasts and errors

```yaml
id: save-demo
start: s
steps:
  s:
    body: [ { row: [ { toast: true } ] } ]   # inline toast slot
    actions:
      - row: [ { button: { textKey: nav.save, action: { type: invoke, name: save-task, toast: { type: success, messageKey: task.saved, ttl: 3s } } } } ]
```

```java
@Action("save-task")
ControllerResult save(ControllerContext ctx) {
  if (!tasks.canSave(ctx.getString("task.id"))) return ctx.fail("Task is locked"); // error toast, user stays
  tasks.save(ctx.getString("task.id"));
  return ctx.stay();                                // YAML success toast shows only on success
}
```

### Fragments

```yaml
fragments:
  ui.nav.confirm_cancel:
    params: [ confirmName ]
    actions: [ { row: [ { button: { textKey: nav.confirm, action: { type: invoke, name: "${confirmName}" } } } ] } ]
```

Fragment files live in `fragments/*.yaml` and do not nest. Use a fragment as `- fragment: { name: ui.nav.confirm_cancel, arguments: { confirmName: archive-confirm } }` in `actions`. Pass that directory to `loom-validate` with `--fragments`. The CLI does not discover a neighbouring `fragments/` folder on its own.

## When to use CLI vs MCP

Use the same validation semantics either way; pick the transport that fits the
environment.

| Situation | Use |
|-----------|-----|
| CI, pre-commit, scripts, no MCP configured | `loom-validate` ([validate.md](../../validate.md)) |
| Cursor or another IDE with `loom-mcp-authoring` in `mcp.json` | `validate_files` / `validate_yaml` ([mcp.md](../../mcp.md)) |
| Paste a single document without paths | `validate_yaml` or `loom-validate --stdin` |
| Read DSL spec, schema, or code catalog without opening the repo | MCP resources `loom://dsl/2.2/*` and `list_diagnostic_codes` |
| Drive a **live** scenario dialog | Runtime `loom_*` tools in a host process — **not** for YAML validation |

Authoring MCP and runtime MCP are different servers. Never call `loom_submit`
to check YAML.

## Verify before finishing

Authoring loop:

```text
write or edit YAML
  → loom-validate or MCP validate_files / validate_yaml
  → read issues
  → fix by code, pointer, and hint
  → repeat until ok is true
  → match invoke / commit / load / source names to the controller
  → when a binding catalog exists: --bindings or validate_files.bindings
  → optional dry_run / loom-validate --dry-run
  → tests and application startup
```

1. Run L0–L2 on the **set**, including fragments:

```bash
./gradlew :scenario-engine-validate:installDist
scenario-engine-validate/build/install/loom-validate/bin/loom-validate \
  --scenarios path/to/scenarios \
  --fragments path/to/fragments \
  --level set \
  --format json
```

Omit `--fragments` when the project has no fragment files. One scenario
file in document mode does **not** report `REF_SCENARIO` for a `call` /
`scenario` / `details` id that lives in another file. Validate the
directory, or pass every file, with `--level set`.

2. Read the exit code and JSON `ok`. Exit `0` and `"ok": true` means no
   `error`. Exit `1` means at least one `error`. Exit `2` is a usage or
   startup failure: fix the command, then run again.

3. Fix every issue with severity `error` using `code`, `pointer`, and
   `hint`. `pointer` is an RFC 6901 path into the document named by
   `source`.

4. Repeat from step 1 until `ok` is `true`.

5. Match every YAML `invoke` / `commit` / `load` / `source` name to a Java
   handler, loader, or choice provider, and match each commit parameter
   type to the input type. When a BindingCatalog exists, pass
   `--bindings` or `validate_files` with `bindings`. `--dry-run` or MCP
   `dry_run` reports unreachable steps.

6. Run the project's tests or application startup. Bootstrap remains the
   final L3 check on live classes.

When authoring MCP is registered (`loom-mcp-authoring`), use the same loop
with `validate_files` or `validate_yaml` and skip the shell. Read
`structuredContent.issues`. Document errors keep `isError: false` with
`ok: false`. Path escapes and size limits use `isError: true` (for example
`PATH_DENIED`). `get_dsl_spec`, `get_dsl_schema`, and
`list_diagnostic_codes` are on the same server. Full tool list:
[mcp.md](../../mcp.md#authoring-server-loom-mcp-authoring).

JSON Schema in `docs/spec/scenario-dsl-2.2.schema.json` is a reference for
editors. It is not the acceptance check.

## If the agent runs a dialog

This section is only for an agent that **drives** a running scenario in a
host that embeds runtime MCP (`LoomMcpServer.start`). Authoring YAML uses
`loom-validate` or authoring MCP above — not `loom_*`.

1. `loom_list_scenarios` or `loom://runtime/scenarios` — pick a scenario id.
2. `loom_start_session` — keep `sessionId`; read `screen`.
3. Loop: `loom_get_state` if needed, then `loom_submit` with **exactly one**
   of:
   - `actionId` from `screen.actions[].id`
   - `choice.value` from the current choice list when `screen.input` is choice
   - `text` only when `screen.mode` is `INPUT`
   - `page` (`first` \| `prev` \| `next` \| `last`) when pagination is shown
4. Stop when the tool returns `done: true`, or call `loom_end_session`.

Do not invent action ids, step ids, or raw scenario actions. Wrong ids yield
`ACTION_NOT_ALLOWED`; unknown `sessionId` yields `SESSION_NOT_FOUND`. See
[mcp.md](../../mcp.md#runtime-server-loom-mcp) and prompt `continue_dialog`.
