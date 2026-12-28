---
name: loom-scenario-dsl
description: Use when writing or editing Loom Scenario Engine YAML descriptors (scenarios/*.yaml, fragments/*.yaml) or Java @ScenarioController / @ScenarioLoad / @ChoiceSource classes under DSL 2.1. Covers the YAML/Java boundary, key cheat-sheet, canonical patterns, and schema validation.
---

# Loom Scenario DSL 2.1

Details live in `docs/spec/`: `scenario-dsl-2.2.md` (the DSL 2.2 draft, cited as §N), `scenario-dsl-2.2.schema.json` (the schema), and `controller-api-2.1.md` (the Java API: annotations, handler signatures, results, loaders, commit handlers, errors). Public English guides: `docs/scenario-dsl.md`, `docs/controllers.md`.

## Implementation status (read first)

The spec describes the 2.1 target. On the engine baseline (branch `telegram-message-formatting`), these are **spec-target, NOT yet implemented**:
- **[TARGET] `load` as a render-time overlay:** runs on every render, memoized per dispatch, never persisted, invisible to handlers. Baseline: runs once on enter and writes into the context.
- **Buffered `commit` with a typed value parameter:** the value is NOT written to `target`; bootstrap and hot deploy check the handler signature and reject `invoke` of value-parameter actions.
- **[TARGET] Errors are toasts:** `fail(msg)` shows a toast, exceptions show a generic toast, and `error.message` is never written.
- **[PARTIAL] Load-time rejection of keys outside 2.1** (spec §17). Step `nextBy`, step `clear`, and `action.type: set` are load errors (issue #6). Other legacy keys called out in §17 may still load until their issues land.
- **`visibleWhen` presence only.** The engine accepts `{ key, filled|empty: <boolean> }`: `false` selects the opposite presence test, a null flag means `true` and warns once. `eq`/`neq`/`isTrue`/`isFalse` are load errors. Operand form `{ filled: k }` / `{ empty: k }` and `visible`+`visibleWhen` exclusivity are spec targets, not implemented yet. Visibility groups are not in the DSL.

## Hard rules (the boundary, §1)

1. **YAML declares structure and bindings only:** steps, rows, items, inputs, static edges (`next`, `goto`), and the names of actions, loaders, choice providers, enums, and message keys.
2. **YAML may only test presence:** `visibleWhen: { filled: k }`, `visibleWhen: { empty: k }`, `field.hideWhenEmpty`, and the filled-input skip. Never compare, branch on, compute, or write values in YAML.
3. **Every decision is made in Java:** branching by value → a handler returns `gotoStep(...)`; state changes → result writes (`set`, `setStep`, `setScenario`, `setSession`, `unset`); value-based visibility → `VisibilityPatch` or a presence key.
4. **Loaders (`@ScenarioLoad`) are read-only.** No domain or session writes, and the result must not depend on how many times they are called.
5. **User-facing errors are toasts.** Return `ctx.fail("...")` or throw; there is no error key in the context.
6. **Every mapping is closed.** Unknown keys are load errors. Do not invent keys; check the spec or the schema.
7. **Quote identifiers YAML would retype** (`"yes"`, `"no"`, `"on"`, numbers, `"2026-01-01"`, §2.6), and any `{…}` value inside a flow mapping (`textKeyPattern: "x.{lower}"`). Bare `yes:`/`no:` keys are allowed only under `field.boolean` (§2.6.1).
8. **Context keys are flat strings.** `a.b` is one key, not a path.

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

Checked by the engine at bootstrap, not by the schema: `start`/`next`/`goto` targets exist; fragment `arguments` = `params`; row ids are unique per step; at most one poll/quiz per step and one toast slot per frame; `load`/`commit`/`invoke`/`source` resolve to Java.

## Java API

Distilled from `docs/spec/controller-api-2.1.md` (cited as API §N); open it only for exact error texts and edge cases. [CURRENT] = in the engine today; [TARGET] = 2.1, not yet implemented.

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

| Annotation | Where | Allowed signature / rule | Status |
|------------|-------|--------------------------|--------|
| `@ScenarioController(id = "…")` | Controller class | `id` equals YAML `id`; needs `@ScenarioDescriptor` | [CURRENT] |
| `@ScenarioController(generic = true)` | Controller class | At most one; no descriptor; fallback handlers for every scenario | [CURRENT] |
| `@ScenarioDescriptor("classpath:…")` | Non-generic controller | `value` or `path` | [CURRENT] |
| `@OnStepEnter("step")`, `@OnStepExit("step")` | Controller method | Params from the binding table except `ActionInvocation`; returns `ControllerResult`, `CallBuilder`, or `void` | [CURRENT] |
| `@Action("name")` | Controller method | Params from the binding table; returns `ControllerResult`, `CallBuilder`, or `void` | [CURRENT] |
| `@OnReturn(step = "…", from = "child")` | Controller method | `ReturnContext`: `from()`, `outcome()` COMPLETED/EXITED, `data()`; same reads and factories as `ControllerContext`. Empty `step` or `from` matches anything | [CURRENT] |
| `@Action("name")` as commit handler | Controller method | As above, plus exactly one value parameter (commit table) | [CURRENT] |
| `@ScenarioLoad("name")` | Method declared on any bean class | `Map<String, Object> m(LoaderContext ctx)`: exactly one parameter; render-time overlay, memoized per dispatch | [CURRENT] |
| `@ChoiceSource("id")` | Bean class implementing `ChoiceProvider` | `List<ChoiceOption> getOptions(ChoiceProviderContext)`; optional `long count(ChoiceProviderContext)` | [CURRENT] |

Duplicate keys fail bootstrap: the same step or action twice in one controller, a `load` name, or a `source` id. Step and action ids in annotations are NOT checked against YAML, so a typo means the handler never runs. Handlers are found on superclasses and interface `default` methods; loaders are not.

### Handler parameters [CURRENT]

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

- [TARGET] `set`, `setStep`, `setScenario`, `setSession`, `unset`, `withToast`, `withSticker` return a new result and are no-ops on `FAIL` (a failure shows exactly one toast). `withLocal`/`withGlobal` [REMOVED], no aliases (today: `withLocal` ≈ `setScenario`, `withGlobal` ≈ `setSession`).
- [CURRENT] `ctx.call(id)` returns `CallBuilder`, not `ControllerResult`. `with(k, v)` / `with(map)` seed the child's `scenario` scope; `toResult()` builds the result. A method declared `ControllerResult` must call `toResult()`. The dispatcher does that when the method is declared `CallBuilder`.
- [TARGET] `step`/`scenario` writes on `complete`/`exit` throw; return data only via `complete(map)`. `withLocal` / `withGlobal` are still accepted.
- Feedback is emitted only after a successful `invoke`. A result toast overrides the YAML `toast`. [CURRENT]
- `fail(msg, cause)` exists only as `ControllerResult.fail`. [CURRENT]

### ControllerContext [CURRENT]

`scenarioId()`, `stepId()`, `action()` (`null` in enter/exit hooks), `actionArgument()`, `get(key)`, `getString(key)`, `get(ContextKey)`, `isFilled(key)`, `scenarioContext()`, `step()` / `scenario()` / `session()`, `adapterContext()`, and the factories `stay()`, `gotoStep(id)`, `complete()`, `complete(map)`, `exit()`, `fail(msg)`. `call(id)` returns `CallBuilder` (see above). Reads go `step → scenario → session`; a blank or present `null` in a nearer scope hides a farther value. Contexts are immutable: change state only through results.

### Context scopes

[CURRENT] The engine stores `step`, `scenario`, and `session`. `ContextKey.step` / `scenario` / `session` declare a name, type, and scope. `withLocal` / `withGlobal` and YAML `details.globalTarget` are **deprecated** (`forRemoval = false`) but supported; prefer `setSession` / `setScenario` / `setStep` and YAML `details.as` (loaded; both `as` and `globalTarget` on one block are a load error). Removal is planned for a later release. `@ScenarioController(returns = {...})` is enforced on `complete(data)` (empty `{}` or `generic = true` keeps an open contract). Items that the code does not do yet stay [TARGET] in the surrounding sections (writes that throw on a frame being removed, `globalTarget` rejected at load in 2.1).

[TARGET] Model of spec §14 (Camunda-style; see spec §14 and `docs/scenario-dsl.md`).
- **`step`**: the current screen. From entering the step until leaving it; survives a call and the return. Tab, filter, page key, `__ui.visible.*`.
- **`scenario`**: the frame (one pass). Input values, drafts, the current object received via `in`/`as`. Default for `set` on a new key.
- **`session`**: user, role, family, settings. NEVER the current object (`task.id`) or drafts.
- **overlay**: `load` output and `<page>.current`/`.total`; render only, never persisted.
- **Reads:** render: overlay → step → scenario → session; handlers, loaders, mode, skip, prefill, `in`: step → scenario → session. One first-*contains* rule for values and "filled" checks; a blank nearer value hides a farther one (`unset` to expose it).
- **Writes:** `set` updates where the key exists, else the declared scope, else `scenario`. `gotoStep(x).setStep(..)` lands in step `x`. Declare shared keys as `static final ContextKey.step/scenario/session(name, Type.class)` fields in any class under the app's scan packages (found by scanning, no annotation; a name with conflicting scope/type fails startup; optional now, mandatory by 1.0); values are typed and must be simple (String, numbers, Boolean, java.time, enum, List/Map).
- **Into a child (call activity):** the child starts empty and does NOT see the caller's step/scenario. Pass data with YAML `in: [keys]` (call, `scenario` action, `details`), `details.as: <key>` for the selected value, or `ctx.call(id).with(k, v)`. `header.inherit` copies nothing; header rows read the ancestor frame.
- **Back:** only `complete(map)`; `exit()` returns nothing; optional `@ScenarioController(returns = {...})`. The calling step RESUMES: no `@OnStepEnter`, no re-call, step scope intact; a call fires no `@OnStepExit`. `@OnReturn` decides; otherwise: pure call step (empty body) + `next` → data `set`, follow `next`; pure without `next` → parent completes with the data; `EXITED` from a pure call step → parent exits too; any other step → data `set`, re-render.
- **Persistence:** typed `ContextCodec`; `step` and `scenario` per frame plus `session`, saved after every event.

### Loaders

- [CURRENT] `LoaderContext(scenarioId, stepId, context, adapter)` where `context` is read-only `step → scenario → session`. Return a `Map`; `null` means empty. The loader runs on each render (memoized per dispatch); the result is a non-persisted overlay invisible to handlers.
- [TARGET] The loader runs on every render, memoized per dispatch. Its result is a non-persisted overlay that handlers do NOT see. Keys equal to `target`, `<target>.entities` or starting with `__ui.` are dropped. An exception gives a generic toast plus a log entry. There is no reload. Inherited header rows read their ancestor's overlay, so an ancestor's calling-step loader also runs during a child render.
- Write loaders that are correct under both: pure and idempotent, returning display keys only. Handlers must never depend on loader keys. Keep view parameters (tab, filter, page) in context keys written by handlers.

### Commit value parameter [CURRENT]

| `input.type` | Parameter | `input.type` | Parameter |
|--------------|-----------|--------------|-----------|
| `text` | `String` (trimmed) | `time` | `LocalTime` |
| `number` | `Long` | `date_time` / `datetime` | `LocalDateTime` |
| `date` | `LocalDate` | `choice` | `String` (option value); the enum type for `source.enum` |
| `boolean` | `Boolean` | | |

- Exactly one value parameter, plus any binding-table types. Bootstrap and hot deploy reject a missing, extra or mistyped value parameter, and a value-parameter action used by `invoke`. The engine does not write `target`. The handler gets only the value, never text entities.
- [CURRENT] A value parameter fails bootstrap today (`unsupported parameter type`). The engine writes the value to `target` and then calls `@Action` with no value. Until the engine catches up, use `ControllerResult apply(ControllerContext ctx)` and read `ctx.get("<target>")`.

### Errors

| Source | [CURRENT] | [TARGET] |
|--------|-----------|----------|
| `fail(msg)` | Global `error.message` = `msg`; no toast | Error toast with `msg` as literal text (not a key) |
| Handler exception | `fail("Handler X#m failed: …")`; cause not logged | Generic toast; logged with cause |
| `Error` / inaccessible handler | Propagates | Propagates |
| Unknown action | `fail("unknown action: <name>")` | Generic toast; logged |

Use `fail(msg)` with a user-safe message for expected business errors. Throw only for bugs, and never put exception text into `msg`. Do not build new screens on `error.message`. [TARGET] The generic toast uses the key `scenario.error.generic` (fallback `Something went wrong. Please try again.`); localise it in the host message source.

### Gotchas (current engine)

- **Context (today):** two scopes; `null` patch values throw; keys can't be deleted; local patches on `complete`/`exit` are lost; a return re-enters the step (enter hook runs again, a `call` step without `next` reopens the child). Write code that the 2.1 model keeps correct.
- **Loaders on superclasses or interfaces are not found**, which gives `Load not found`. Annotate the concrete class.
- Commit-result toast/sticker is applied as for `invoke`. Enter-hook feedback is still dropped; confirm via the next step's text instead.
- **A `ChoiceProvider` behind a Spring proxy** (`@Transactional`, AOP) may break bootstrap with an NPE, because `@ChoiceSource` is not `@Inherited`. Keep providers unproxied and delegate to a transactional service.
- Hot deploy runs the same checks as startup, including `load`/`commit` names and commit handler signatures.
- **Navigation from `@OnStepExit` is ignored.**
- **Legacy `name: op:arg` resolves `@Action("op")`.** Always use `name` + `argument`.
- **`count: true` and `Countable` still work today but are removed in 2.1** (`<path> has unknown field: count`). Use the counter pattern below.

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

### Input with buffered commit and a typed parameter [CURRENT]

On the current engine, drop `String value` and read `ctx.getString("task.title")` (see Commit value parameter).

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

### Branch by value [TARGET]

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

### Load provider, tabs, counters, and paging [TARGET semantics]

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

Precedence: `__ui.visible.<id>` > `visibleWhen` > `visible`. [TARGET] Declaring both `visible` and `visibleWhen` on one element is a load error (Q6); the schema rejects it.

### Toasts and errors [TARGET]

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

Fragment files live in `fragments/*.yaml` and do not nest. Use it as `- fragment: { name: ui.nav.confirm_cancel, arguments: { confirmName: archive-confirm } }` in `actions`.

## Verify before finishing

1. Validate every touched YAML against the schema. YAML 1.1 is used, as in the engine, and bare `yes`/`no` keys of `field.boolean` are normalised:

```bash
python3 -m venv /tmp/loomv && /tmp/loomv/bin/pip -q install jsonschema pyyaml
/tmp/loomv/bin/python - path/to/changed.yaml <<'PY'
import sys, json, yaml, jsonschema
def norm(n, parent=None):
    if isinstance(n, dict):
        return {({True: "yes", False: "no"}.get(k, k) if parent == "boolean" else k): norm(v, k) for k, v in n.items()}
    return [norm(x) for x in n] if isinstance(n, list) else n
schema = json.load(open("docs/spec/scenario-dsl-2.2.schema.json"))
bad = 0
for f in sys.argv[1:]:
    for e in jsonschema.Draft202012Validator(schema).iter_errors(norm(yaml.safe_load(open(f)))):
        bad += 1; print(f, "/".join(map(str, e.absolute_path)), e.message[:200])
sys.exit(1 if bad else 0)
PY
```

2. Check by hand what the schema cannot: step references, fragment `params`/`arguments`, unique row ids, a Java method for every `invoke`/`commit`/`load`/`source`, and a commit parameter type that matches the input type.
3. Run the project's tests or app startup. Bootstrap fails fast on binding errors.
4. Report every [TARGET] feature you used, so the user knows what needs engine support.
