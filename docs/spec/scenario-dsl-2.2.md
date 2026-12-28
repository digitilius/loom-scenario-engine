# Loom Scenario DSL — Specification

| | |
|--|--|
| DSL version | 2.2 |
| Status | Draft (normative target) |
| Engine baseline | `digitilius/loom-scenario-engine` |
| Decisions | GitHub issues #8 and #9 (2026-10-09) |
| Scope | Scenario YAML documents, fragment documents, and the engine behaviour they bind to |

This file is the DSL 2.2 draft normative target. It is not a description of
the engine. The implemented reference is DSL 2.1:
[../scenario-dsl.md](../scenario-dsl.md).

The implementation-status notes in this draft were not re-audited
against later engine changes. A block marked `Implementation status` is still target behaviour that may differ from
the code.

## 0. Conventions

0.1. The key words MUST, MUST NOT, SHOULD, SHOULD NOT, and MAY are to be interpreted as in RFC 2119.

0.2. *Document* means one scenario YAML file. *Fragment document* means one fragment YAML file. *Loader* means `ScenarioYamlLoader` and `FragmentYamlLoader` together with the bootstrap validators.

0.3. *Load error* means a `ScenarioParseException` raised while a document is loaded, bootstrapped, or hot-deployed. *Runtime error* means a `ScenarioRuntimeException` raised while a session is being dispatched, unless another class is named.

0.4. Message patterns are quoted verbatim from the engine. `<path>` is the dotted document path, prefixed by the source label (for example `scenarios/home.yaml: steps.ask.input`). Other `<...>` tokens are placeholders.

0.5. A block marked `> Implementation status:` describes target behaviour that differs from the engine on the baseline branch. Everything not so marked describes the baseline behaviour.

0.6. Proposed extensions (visibility groups, `url`/`share` actions, quiz answers, `@Guard`, generated step constants) and stable error codes are not part of this specification. They are tracked in a separate RFC.

## 1. Boundary rule

1.1. A document declares structure (steps, rows, items, inputs, navigation edges) and bindings to Java (controller actions, loaders, choice providers, enums, message keys).

1.2. A document MAY test whether a context value is present (`visibleWhen.filled` / `visibleWhen.empty`, `field.hideWhenEmpty`, the filled-input rule). A document MUST NOT branch on a value, compare values, compute values, or write context state. These belong to the controller.

## 2. Lexical rules

2.1. A document MUST be a single YAML mapping. Otherwise the loader fails with `<source>: scenario YAML root must be a mapping`.

2.2. A repeated mapping key MUST be rejected. Malformed YAML MUST be reported as a load error naming the document.

2.3. Loader limits are fixed: 2 MiB of source per document, 50 aliases per collection, 50 levels of nesting.

2.4. Every mapping block defined in this specification is closed. An unknown key MUST be rejected with `<path> has unknown field: <key>`. `visibleWhen` and `ref` arguments use the wording `<path> has unknown key: <key>`.

2.5. Value classes:

| Class | Accepted YAML | Error |
|-------|---------------|-------|
| identifier | string | `<path> must be a string` |
| non-blank identifier | non-blank string | `<path> must not be blank` |
| display text | string, number, or boolean (stringified) | `<path> must be a string, number, or boolean` |
| boolean | YAML boolean | `<path> must be a boolean` |
| count | unquoted whole number, fits `int` | `<path> must be a non-negative integer` / `<path> must be a positive integer` |
| bound | unquoted whole number, fits `long` | `<path> must be an integer` / `<path> must fit in a 64-bit integer` |
| scalar | string, number, or boolean | `<path> must be a scalar` |

2.6. Identifiers, step ids, context keys, message keys, provider ids, loader names, and action names are identifiers. A value that YAML would read as a number, boolean, or timestamp MUST be quoted.

2.6.1. Documents are read as YAML 1.1 (SnakeYAML). Bare `yes`, `no`, `on`, `off`, `true`, and `false` are booleans, and an unquoted `2026-01-01` is a timestamp. Mapping keys are strings. The one exception is the `yes`/`no` keys of `field.boolean` (§10.4): the loader accepts them bare and normalises the booleans `true`/`false` back to `yes`/`no`. Everywhere else, a non-string key is an unknown field. External validators MUST apply the same normalisation.

2.7. Context keys are flat strings. `a.b` is one key and does not denote traversal.

## 3. Scenario document

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `id` | identifier | yes | — | MUST equal the id of the bound controller under annotation bootstrap |
| `start` | identifier | yes | — | MUST name a key of `steps` |
| `steps` | mapping of step id → step | yes | — | — |
| `header` | list of header entries | no | empty | §6 |
| `resumable` | boolean | no | `false` | Consulted only by the blocking `ScenarioRenderer` API |

Errors:
- `<source>: root.steps is required`
- `<source>: root.steps must be a mapping`
- `<source>: root start step not found: <start>`

The root scenario of a runtime is configured by the host and defaults to `home`.

## 4. Step

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `body` | list of row entries | yes | — | MAY be empty (`[]`); §7 |
| `actions` | list of row entries | no | empty | §7, §11 |
| `input` | mapping | no | — | §13 |
| `next` | identifier | no | — | MUST name a step of the same scenario; MUST NOT be combined with `input.details` |
| `call` | mapping | no | — | §4.2 |
| `load` | non-blank identifier | no | — | Render-time data provider, §4.3 |
| `image` | mapping | no | — | §4.1 |
| `query` | identifier | no | — | Retained in the model; no engine behaviour |

Errors:
- `<path>.body is required`
- `<path>.next references unknown step: <id>`
- `<path>.next is not allowed when input.details is set`

### 4.1 `image`

| Key | Type | Required | Default |
|-----|------|----------|---------|
| `classpath` | non-blank identifier | yes | — |

The engine passes the path through to the adapter and does not load the resource. A step image overrides the header image (§6).

### 4.2 `call`

```yaml
call: { type: scenario, id: address-picker, header: { inherit: true }, in: [order.id] }
```

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `type` | identifier | yes | — | MUST be `scenario` (otherwise `<path>.type must be scenario`) |
| `id` | non-blank identifier | yes | — | MUST name a registered scenario after bootstrap. A self-call is allowed. |
| `header` | mapping `{ inherit: boolean }` | no | `inherit: false` | §6.3 |
| `in` | list of non-blank identifiers, no duplicates | no | `[]` | Keys copied from the caller into the child's `scenario` scope (§5.7.1) |

### 4.3 `load`

```yaml
load: wishesList
```

`load` is a non-blank identifier. It MUST match exactly one `@ScenarioLoad("<name>")` method. Only the scalar form is defined.

> Implementation status: the mapping `{ name, scope: global|local }` is rejected (`<path> must be a string`).

Loader method contract:
- A loader is a Spring bean method annotated `@ScenarioLoad(value)`.
- It takes exactly one `LoaderContext` parameter. The context reads keys by the handler rule of §14.2 (`step → scenario → session`) and is read-only.
- It returns a `Map`, or `null` for an empty result. Null keys are dropped.
- A loader MUST be side-effect free. It MAY read the context and query services. It MUST NOT change domain or session state, and it MUST NOT depend on how many times it is invoked.

Semantics:

4.3.1. **Render-time provider.** The loader runs whenever a frame of the declaring step is rendered (§5.2). This includes the render after an `invoke` that returns `stay()`, after page navigation, after rejected input, and after a return from a child scenario. It is not tied to step enter.

4.3.2. **Memoization.** Within one dispatch, the loader of a step is invoked at most once, and repeated renders of the same step in that dispatch reuse the result. Each new dispatch invokes it again.

4.3.3. **Overlay.** The returned map is the *overlay* of the frame.
- Rows read the overlay of the frame that declares them. Inherited header rows (§6.3) read the overlay of their ancestor frame, computed by that frame's current step loader (the calling step), at most once per dispatch.
- It is NOT written to any context scope (§14).
- It is NOT persisted through `ScenarioStore`.
- It is discarded at the end of the dispatch.

Reads see the overlay according to §14.2.

4.3.4. **Reserved keys.** An overlay entry is dropped and reported to diagnostics when its key:
- equals the step's `input.target`, or
- equals `<target>.entities`, or
- starts with `__ui.`.

4.3.5. **Failure.** When a loader throws:
- the frame is rendered without an overlay;
- the generic error toast is emitted (§5.10);
- the exception is logged to diagnostics;
- the user stays on the step, and no transition or context change occurs.

4.3.6. **Parameters.** One-time initialisation belongs to `@OnStepEnter` (§5.1). This covers defaults, resolved ids, and the initial page.

Parameters that select what a loader shows (a tab `viewMode`, a filter, a page) are `step` scope values (§14):
- a controller writes them, typically from an `invoke` handler that returns `stay()` with a context patch;
- the next render recomputes the overlay.

The DSL and the controller API have no "reload" operation.

Bootstrap errors:
- `@ScenarioLoad value must not be blank on <class>#<method>`
- `Duplicate @ScenarioLoad name: <name>`
- `Loader <class>#<method> must accept LoaderContext`
- `Loader <class>#<method> must return Map`
- `Load not found: name=<name> scenario=<id> step=<step>`

> Implementation status: implemented (issue #9). The loader runs at render time with a per-dispatch memoized overlay; failures emit the generic error toast and `ScenarioDiagnostics` (`LOADER`) without writing `error.message` or skipping `@OnStepEnter`. Only scalar `load: <name>` is accepted.

## 5. Step lifecycle

5.1. **Enter.** A step is entered when it becomes the current step of a frame: at the scenario start, by `goto`, or by `next`. A return from a child does NOT enter the calling step; it resumes it (§5.7.2). On enter, the step scope is empty (§14). Entering is a one-time initialisation and runs these phases in order:

1. **Enter hook.** `@OnStepEnter` is dispatched.
   - `FAIL`: the error toast is emitted (§5.10) and the enter guard is armed. A child frame then exits to its caller; a root frame stays on the step.
   - Any other non-`STAY` result: the guard is armed and the result is applied (goto, call, complete, exit).
   - `STAY`: any patch is applied and the next phase runs.
2. **Filled-input skip.** If the rule in §13.4 holds, the step is left by `next` without rendering. More than 32 consecutive skips are a runtime error.
3. **Arm.** The enter guard is armed.
4. **Call.** If `call` is declared, the step is suspended and the child scenario is pushed (§4.2, §5.7.1).

Step enter does NOT invoke the loader (§4.3).

> Implementation status: step enter no longer runs `load` (§4.3). Step `clear`, step `nextBy`, and action `type: set` are rejected at load (§17, issue #6). An enter-hook `FAIL` on the baseline still stores `error.message` instead of emitting a toast. A return from a child re-enters the calling step on the baseline (§5.7.2).

5.2. **Render.** Every dispatch ends with one render of the current frame, after all state changes of that dispatch. A render:

1. evaluates the step's loader, if declared, into the overlay (memoized per dispatch, §4.3);
2. builds the header rows, then the body rows, then the action rows. Each row and button is filtered by visibility (§7.2), and the interaction mode is derived from §13.3;
3. emits the feedback collected during the dispatch, including the error toasts of §5.10.

Constraints:
- A render MUST NOT run controller hooks.
- A render MAY write the clamped page index of a paginated choice into its `page` key in the step scope. It writes `<page>.current` and `<page>.total` into the overlay (§13.9).
- `stay()` and page navigation lead to a render without re-entering the step.

5.3. **Input.** An accepted input value (§13) is handled by one of two rules:

1. Without `commit`, the value is stored under `target` by the write rule of §14.4 and the step advances (§5.5).
2. With `commit`, the value is handed to the commit handler and is NOT stored (§13.5).

5.4. **Action.** A button action is applied as defined in §12.

5.5. **Advance.** After an accepted input, or a `STAY` commit result, the engine follows `next` if declared. Otherwise the step stays current.

5.6. **Leave.** Every transition that leaves the current step dispatches `@OnStepExit` exactly once before navigating. This covers goto or `next` to another step, complete, exit, and cancel. Leaving clears the step scope. A call does not leave the step: it suspends it and runs no exit hook (§5.7.1).
- A `FAIL` from the exit hook vetoes the transition, emits the error toast (§5.10), and leaves the user on the step.
- `goto` to the current step does not leave it and runs neither hook.

> Implementation status: the baseline also dispatches `@OnStepExit` before a call, and its `FAIL` vetoes the call.

5.7. **Call and return.** A child scenario works like a BPMN call activity: it runs in its own frame, isolated from the caller, and data crosses the boundary only by explicit mappings.

5.7.1. **Call.** A frame pushes a child through a step `call` (§4.2), a `scenario` action (§12), `details` (§13.10), or a controller `CALL` result. The calling step is *suspended*: it is not left, `@OnStepExit` is not dispatched, and its step scope is kept. The child frame starts with empty `step` and `scenario` scopes. The in-mapping then writes into the child's `scenario` scope:
- `in: [<key>, …]` on `call`, a `scenario` action, or `details`: each key is read in the caller by the handler rule of §14.2 and written under the same name. A key that no caller scope contains is not written.
- `details`: the selected value, under `as` (default: the input `target`).
- a controller `CALL`: the entries of `call(id).with(…)` (API §4).

Then the child's start step is entered (§5.1). The child does not see the caller's `step` and `scenario` scopes; the `session` scope is shared. Inherited header rows read the caller frame without copying it (§6.3).

5.7.2. **Return.** A child ends with the outcome `COMPLETED` (`complete`, `complete(data)`) or `EXITED` (`exit`, or an enter-hook `FAIL` in the child, §5.1). Its frame is popped and the calling step is *resumed*:
- `@OnStepEnter` is NOT dispatched and a step `call` is NOT pushed again;
- the calling step's scope is intact.

If the caller's controller declares a matching `@OnReturn` handler (API §3), it is dispatched with the outcome and the returned data; its result is applied as for `@Action`, and the data is not written anywhere automatically. Otherwise the defaults apply. A *pure call step* declares `call`, an empty `body`, and no `actions` or `input`.

| Calling step | `COMPLETED` | `EXITED` |
|--------------|-------------|----------|
| Pure call step with `next` | Data written (below); follow `next` | The caller frame exits too (§5.7.4) |
| Pure call step without `next` | The caller frame completes with the same data | The caller frame exits too |
| Step with `call` that is not pure | Data written; follow `next` if declared, else render | Render the step |
| Any other step (`scenario` action, `details`, controller `CALL`) | Data written; render the step | Render the step |

"Data written" means each entry of the returned data is written into the caller frame by the write rule of §14.4.

5.7.3. **Out-mapping.** `complete(data)` is the only way to return data; `exit` returns none. A child controller MAY declare its returned keys (`@ScenarioController(returns = …)`, API §1); then a key outside the declaration is a runtime error: `Scenario <id> returned undeclared key <key>; declared: [<keys>]`. Writes into the child's own `step` or `scenario` scope in a `complete` or `exit` result are a runtime error (§14.4).

5.7.4. **Propagation.** "The caller frame exits/completes too" applies the same transition to the caller as if its controller had returned `exit()` or `complete(data)`, including `@OnStepExit` of the calling step, the return to its own caller, and §5.9 for the root.

> Implementation status: resume after return is implemented (`@OnReturn`, defaults per §5.7.2); a step `call` without `next` propagates a child `complete(data)` to the parent. YAML `in:` on `call`, `scenario` actions, and `details` is implemented (§5.7.1). Declared `@ScenarioController(returns)` is enforced at `complete(data)` (§5.7.3). Local patches on `complete`/`exit` are discarded silently. Writes that target the completing frame's own `step` or `scenario` scope in a `complete` or `exit` result are not yet rejected (§14.4).

5.8. **Bounds.** Each bound below raises a runtime error:

| Bound | Error |
|-------|-------|
| 64 chained step entries per dispatch | `Transition chain exceeded 64 steps at scenario <id> step <step>` |
| 32 skipped input steps | `Input skip chain exceeded 32 steps at scenario <id> step <step>` |
| 32 frames | `Scenario call depth exceeded 32 frames while calling <child> from scenario <id> step <step>` |

5.9. **Root.**
- `COMPLETE` on the root restarts the root.
- `exit` on the root restarts it, or ends the session when `dismissOnRootExit` is set.
- `cancel` drops all frames and restarts the root.
- A restart keeps the session scope. Only `dismissOnRootExit` clears it.

5.10. **User-facing errors.** Errors meant for the end user are delivered only as toasts of type `error`, on the default channel.

| Source | Toast text | Diagnostics |
|--------|-----------|-------------|
| `ControllerResult.fail(message)` from any handler (enter, exit, action, commit) | `message` | MAY be logged |
| Exception thrown by a handler | generic error toast | MUST be logged with the cause |
| Exception thrown by a loader (§4.3.5) | generic error toast | MUST be logged with the cause |
| `invoke` or `commit` action not resolvable at runtime | generic error toast | MUST be logged |
| Input parse failure (§13.2) | resolved `scenario.input.parse-error` (fallback `Invalid input`) | — |
| Input validation failure (§13.2) | resolved validation key (for example `scenario.input.validation.text.maxLength`) | — |

Rules:
- After a user-facing error, the user stays on the current step. The only exception is an enter-hook `FAIL` in a child frame (§5.1).
- `fail(message)` shows `message` literally as the error toast text; it is not resolved as a message key. Localisation keys for `fail` are a possible future extension.
- Feedback attached to a `FAIL` result (toast or sticker) is ignored. A failed dispatch shows exactly one toast, the error toast.
- The generic error toast never shows exception text. Its text is the message key `scenario.error.generic`, resolved through the host `ScenarioMessageResolver` for the render locale, like `scenario.input.parse-error`. When the key is unresolved, the engine falls back to `Something went wrong. Please try again.`. A host overrides or localises it in its message source, for example `scenario.error.generic=Что-то пошло не так. Попробуйте ещё раз.`.
- The engine MUST NOT write `error.message`. That key is not part of the DSL contract. A host MAY maintain its own keys.
- Developer errors are not toasts. Load errors (`ScenarioParseException`) and the runtime errors of §16 propagate to the host.

> Implementation status: the baseline writes global `error.message` for `fail`, exit veto, enter `FAIL`, loader failure, unknown action, parse failure, and validation failure, and it emits no toast for a `FAIL`. A handler exception becomes a `FAIL` whose text names the handler method. There is no generic error toast.

## 6. Header

6.1. Each `header` entry MUST be a mapping with exactly one key: `row`, `fragment`, or `image`. Otherwise: `<path> must contain exactly one key: row, fragment, or image`.

6.2. Header rows:
- accept the body items allowed in §10.1 except `poll`, `quiz`, and `toast`;
- MUST NOT contain buttons;
- MUST have row ids unique within the header;
- allow at most one `image` entry (`<path> must contain at most one image entry`).

A fragment reference in a header expands the fragment's `body`.

6.3. With `header.inherit: true` on a `call`, a `scenario` action, or `details`:
- the ancestor header rows render before the child's own header rows;
- the nearest declared header image wins;
- nothing is copied into the child: its scopes start as in §5.7.1;
- the ancestor header rows resolve keys in their ancestor frame: overlay of that frame (§4.3.3) → its `step` scope (the suspended calling step) → its `scenario` scope → `session`. The ancestor overlay comes from that frame's calling-step loader, evaluated at most once per dispatch. A failure of that loader is handled as in §4.3.5, and the rows render without that overlay.

> Implementation status: the baseline copies the whole parent local context into the child, including `__ui.visible.*` and input targets, and has no overlay.

`header` on these elements accepts only `inherit`.

## 7. Rows

7.1. A row entry in `body`, `actions`, or `header` is a mapping with exactly one key: `row` or `fragment` (`header` also allows `image`). A row has two forms:

```yaml
- row: [ { text: "Name:" }, { field: { source: user.name } } ]
- row: { id: details, visibleWhen: { filled: user.name }, items: [ { field: { source: user.name } } ] }
```

| Key (mapping form) | Type | Required | Default | Constraints |
|--------------------|------|----------|---------|-------------|
| `items` | list of items | yes | — | — |
| `id` | non-blank identifier | no | — | Unique across `body` and `actions` of a step (`<path> has duplicate row id: <id>`) |
| `visible` | boolean | no | `true` | — |
| `visibleWhen` | mapping | no | — | §7.2 |

Each item is a mapping with exactly one key (`<path> must contain exactly one key`).

A row containing `separator`, `poll`, `quiz`, `quote`, or `pre` MUST contain only that item: `<path> with separator, poll, quiz, quote, or pre must contain only that item`.

### 7.2 Visibility

7.2.1. `visibleWhen` is a presence test on one context key. The key is the operand, and no other value is written:

```yaml
- row: { visibleWhen: { filled: wish.cost }, items: [ { field: { source: wish.cost } } ] }       # shown while wish.cost has data
- row: { visibleWhen: { empty: wishes.listCount }, items: [ { message: wishes.empty } ] }       # shown while wishes.listCount has no data
```

| Key | Type | Meaning |
|-----|------|---------|
| `filled` | non-blank identifier (context key) | Visible when the key is filled |
| `empty` | non-blank identifier (context key) | Visible when the key is not filled |

Why there are two operators:
- The DSL has no negation operator.
- `filled` shows an element when data is present, for example a "Cost" row.
- `empty` shows an element when data is absent, for example an empty-state hint or a "Set cost" button.
- Together they cover both outcomes of one presence test.

Rules:
- Exactly one of `filled` and `empty` MUST be present, and no other key is allowed. Errors: `<path> must contain exactly one operator`, `<path> has unknown key: <key>`.
- A key is filled when its resolved value (§14.2, render-time reads) is non-null and its string form is non-blank.
- `visibleWhen` is accepted on mapping-form rows (body, header, actions) and on buttons (§11). It is not accepted on fragment references.

> Implementation status: the engine uses `{ key: <key>, <operator>: <value> }`. `filled: true` is filled and `filled: false` is empty; `empty: true` is empty and `empty: false` is filled. A null `filled:` or `empty:` means `true` and logs one warning per path. `eq`, `neq`, `isTrue`, and `isFalse` are rejected at load (§17). Target: the operand form above (without a separate `key` field). Visibility groups are not part of the DSL.

7.2.2. Effective visibility of an identified row or button is resolved in this order:

1. A `step` scope value `__ui.visible.<id>` written by a controller (§14.3). It MUST be a `Boolean`; any other value fails rendering with `IllegalStateException`: `Visibility override __ui.visible.<id> must be Boolean, got <type>`.
2. Otherwise `visibleWhen`, when declared.
3. Otherwise `visible`.

A row or button MUST NOT declare both `visible` and `visibleWhen`. Declaring both is a load error (§15): `<path> declares both visible and visibleWhen; use one of them`. Use `visibleWhen` for a presence test, `visible` for a static default, and `__ui.visible.<id>` for a decision by value.

> Implementation status: the baseline accepts both, and `visibleWhen` silently wins over `visible` (`RowVisibility.isVisible`).

7.2.3. Hidden rows produce no output. An action row whose buttons are all hidden is omitted.

## 8. Fragments

8.1. Fragment documents are discovered at `classpath*:/fragments/**/*.{yaml,yml}` under annotation bootstrap. Directory loading also reads a sibling `fragments` directory.

8.2. A fragment document's root is `fragments:`, a mapping of fragment name → fragment.

| Key | Type | Required | Constraints |
|-----|------|----------|-------------|
| `params` | list of identifiers | when placeholders are used | Unique names. The set MUST equal the set of `${name}` placeholders used. |
| `body` | list of row entries | one of `body`/`actions` | — |
| `actions` | list of row entries | one of `body`/`actions` | — |

Additional rules:
- A fragment document with no content is a load error.
- A `fragment` key anywhere inside a fragment document is a load error. Fragments do not nest.

8.3. Reference (a top-level entry of `body`, `actions`, or `header`):

```yaml
- fragment: { name: nav.confirm-cancel, arguments: { invokeName: save }, id: confirm, visible: true }
```

| Key | Type | Required | Constraints |
|-----|------|----------|-------------|
| `name` | non-blank identifier | yes | Registered fragment |
| `arguments` | mapping name → scalar | when `params` exist | Keys MUST equal `params`. Values are stringified. |
| `id` | non-blank identifier | no | Fragment MUST expand to one row. MUST NOT conflict with a row id inside the fragment. |
| `visible` | boolean | no | Same single-row and conflict rules as `id` |

Errors:
- `<path> arguments mismatch for fragment '<name>': declared=<set>, provided=<set>`
- `<path> id/visible require fragment '<name>' to expand to exactly one row`
- `<path> references fragment '<name>' which has no <body|actions> rows`
- `fragment references are not allowed inside a row at <path>`

8.4. Expansion is purely textual and happens at load time. A body or header reference uses the fragment's `body`; an actions reference uses its `actions`. `${name}` substitution is unrelated to runtime `{0}` formatting.

## 9. Text

### 9.1 Resolvable text

A resolvable text is either a literal (`text`) or a message key (`textKey`), optionally with `args` and `format`. Accepted forms by location:

| Location | Scalar means | Mapping keys | `args` | `format` |
|----------|--------------|--------------|--------|----------|
| `text` item | literal (display text) | `text` | yes | yes |
| `message` item | key | exactly one of `text`, `textKey` | yes | yes |
| `quote` item | literal (display text) | exactly one of `text`, `textKey` | yes | no |
| `pre` item | literal (display text) | exactly one of `text`, `textKey`; `language` | yes | no |
| `button` | — | exactly one of `text`, `textKey` | yes | no |
| `field` label | — | at most one of `label`, `labelKey` | yes | no |
| `input.prompt` | key | exactly one of `message`, `text`, `textKey` | yes | yes |
| `input.emptyState`, pagination labels | key | exactly one of `text`, `textKey` | yes | yes |
| `poll`/`quiz` `question`, `explanation` | key | exactly one of `text`, `textKey` | yes | no |
| `poll`/`quiz` option | literal (display text) | exactly one of `text`, `textKey` | yes | no |
| toast `message` | key | exactly one of `text`, `textKey` | no | no |

Errors:
- `<path> requires text or textKey`
- `<path> must not contain both text and textKey`
- `<path> does not support textKey`
- `<path> requires text, textKey, or message`
- `<path> must not contain more than one of text, textKey, and message`

### 9.2 Arguments

Patterns use `java.text.MessageFormat` placeholders `{0}`, `{1}`, … Each `args` entry is a mapping with exactly one of the following:

| Form | Keys | Constraints |
|------|------|-------------|
| reference | `ref` (non-blank identifier), optional `format` | `format` ∈ `number`, `date`, `datetime`, `time` |
| literal | `literal` (scalar, not null) | No other key |

Resolution rules:
- `ref` reads by the render-time rule of §14.2. A missing or null value renders as an empty string.
- `format` requires `Number`, `LocalDate`, `LocalDateTime`, or `LocalTime` respectively. A wrong non-null type fails rendering with `IllegalArgumentException`.

Errors:
- `<path> must be a mapping with ref or literal`
- `<path> must contain exactly one of ref or literal`
- `<path> literal argument must contain only literal`
- `<path>.format has unsupported value: <token>`

### 9.3 Whole-string `format`

9.3.1. `format` is a single token or a non-empty list of tokens from `bold`, `italic`, `underline`, `strikethrough`, `spoiler`, `code`. `code` MUST stand alone. The style applies to the entire resolved string.

Errors:
- `<path> has unsupported value: <token>`
- `<path> must be a style token or a list of style tokens`
- `<path> must not be empty`
- `<path> code cannot be combined with other styles`

9.3.2. A scalar form carries no format. For `input.prompt`, the styles are exposed to the adapter as `promptFormat`, and the prompt text is not markup-parsed. `input.emptyState` and pagination-label formats are exposed the same way: `emptyFormat` on the empty message, and `format` on each pagination button.

### 9.4 Inline markup

9.4.1. Inline markup is parsed in the patterns of `text`, `message`, and `quote` items, in inline toast quotes, and in field labels whose `valueStyle` is not `plain`. It is parsed before `{n}` substitution, and substituted values are never parsed. Markup is NOT parsed in buttons, prompts, `pre`, poll and quiz text, `emptyState`, or field values.

| Marker | Style |
|--------|-------|
| `*x*` | bold |
| `_x_` | italic |
| `__x__` | underline |
| `~x~` | strikethrough |
| `\|\|x\|\|` | spoiler |
| `` `x` `` | inline code; no nesting inside |
| `[label](url)` | link; the label MAY nest styles; the URL ends at the `)` balancing its `(` |

9.4.2. Further rules:
- Unmatched markers stay literal.
- `*` surrounded by spaces stays literal.
- Escapes: `\*` `\_` `\~` `` \` `` `\|` `\[` `\]` `\(` `\)` `\\`.
- An unbalanced `(` inside a link URL leaves the whole construct literal.
- Entity offsets are UTF-16 code units.

## 10. Body items

### 10.1 Placement

| Item | body | header | actions |
|------|------|--------|---------|
| `text` | yes | yes | no |
| `message`, `field`, `markdown`, `quote`, `pre`, `separator` | yes | yes | no |
| `poll`, `quiz`, `toast` | yes | no | no |
| `button` | no | no | yes |

Errors:
- `<item> items are allowed only in body at <path>`
- `<item> items are not allowed in header at <path>`
- `button items are allowed only in actions at <path>`
- `text items are not allowed in actions at <path>`
- `Unsupported item type at <path>: <key>`

Action rows contain only buttons. A document contains no inert elements.

> Implementation status: the baseline accepts `text` in action rows and renders nothing for it.

Consecutive inline items (`text`, `message`, non-quote `field`, `separator`) of one row render as one line. `markdown`, `quote`, `pre`, and quote-style fields break the line.

### 10.2 `text`

Display-text scalar, or mapping `{ text, args?, format? }`. `textKey` is rejected.

### 10.3 `message`

Key scalar, or mapping `{ text | textKey, args?, format? }`.

### 10.4 `field`

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `source` | identifier | yes | — | Context key |
| `label` | display text | no | source key | Exclusive with `labelKey` |
| `labelKey` | non-blank identifier | no | source key | Exclusive with `label` |
| `args` | list | no | empty | Requires `label` or `labelKey` (`<path>.args requires label or labelKey`) |
| `showLabel` | boolean | no | `true` | — |
| `hideWhenEmpty` | boolean | no | `false` | Omit the field while the value is not filled (§13.3) |
| `boolean` | mapping `{ yes: key, no: key }` | no | `nav.yes`/`nav.no` labels | Both keys required (`<path> must contain both yes and no`). The keys MAY be bare or quoted; bare `yes`/`no` are YAML 1.1 booleans and are normalised (§2.6.1). The values are message keys and follow §2.6. |
| `valueStyle` | `plain` \| `bold` \| `code` \| `quote` | no | `plain` | `<path> must be plain, bold, code, or quote` |

`valueStyle` semantics:
- `plain` renders `label: value` with no styles and no markup parsing of the label. This is the 2.0 rendering.
- `bold` and `code` style the value inline as `label: value`, and the label is markup-parsed. The separator is a single space when the label already ends with `:`.
- `quote` renders the label (when shown, markup-parsed) as a separate line, then the value as a quote block. Entities come from the context key `<source>.entities` (a JSON entity list) when present.
- The value itself is never markup-parsed.

Boolean rendering: a `Boolean` value, or a key present with a null value, is rendered through the boolean labels. A non-boolean value under a declared `boolean` mapping fails rendering.

### 10.5 `separator`

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `symbol` | display text | no | `-` | Non-empty |
| `repeat` | count | no | `20` | ≥ 0; `0` renders nothing |

The value MUST be a mapping (`<path> must be a mapping with symbol and/or repeat`).

### 10.6 `markdown`

Scalar: a non-blank literal classpath path. Mapping: `{ ref: <context key> }`. A null or blank resolved path renders nothing. The adapter loads the resource.

### 10.7 `quote`, `pre`

- `quote` emits a quote block.
- `pre` emits a preformatted block. `language` (non-blank) is passed through to the adapter. `{n}` substitution applies; markup does not.

### 10.8 `poll`, `quiz`

| Key | Type | `poll` | `quiz` | Constraints |
|-----|------|--------|--------|-------------|
| `question` | resolvable text | required | required | — |
| `options` | list, 1–12 entries | required | required | — |
| `isAnonymous` | boolean | optional | optional | — |
| `allowsMultipleAnswers` | boolean | optional | rejected | — |
| `correct` | positive count | rejected | required | 1-based; ≤ number of options |
| `explanation` | resolvable text | rejected | optional | — |

Constraints:
- A step body MUST contain at most one `poll` or `quiz` (`<path> must contain at most one poll or quiz item`).
- Answers are owned by the adapter. The item declares no input target.

### 10.9 `toast` placeholder

Forms: `toast: true`, `toast: {}`, `toast: { id: <non-blank> }`. `toast: false` is rejected (`<path> must be true, {}, or { id: ... }`).

Rules:
- A frame (header plus body) MUST contain at most one placeholder (`<path> must contain at most one toast placeholder`).
- Active inline feedback fills the placeholder.
- Without a placeholder, the feedback quote is inserted before the first body block.

## 11. Button

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `text` / `textKey` | resolvable text | exactly one | — | `<path> requires text or textKey` |
| `args` | list | no | empty | §9.2 |
| `action` | mapping | yes | — | §12 (`<path>.action is required`) |
| `id` | non-blank identifier | no | — | Target of `__ui.visible.<id>` |
| `visible` | boolean | no | `true` | §7.2 |
| `visibleWhen` | mapping | no | — | §7.2 |

The legacy `command` key is rejected: `<path>.command is not supported; use action`.

## 12. Actions

12.1. Every action mapping MUST have a non-blank string `type`. Errors:
- `<path>.type is required`
- `<path>.type must be a non-blank string`
- `<path> has unknown action type: <type>`

| `type` | Keys | Effect |
|--------|------|--------|
| `goto` | `step` (required) | Moves to a step of the current scenario. The target is validated at load time (`<path> goto references unknown step: <id>`). |
| `scenario` | `id` (required), `header`, `in` | Pushes a child scenario (§5.7) |
| `invoke` | `name` (required), `argument` (string), `toast`, `sticker` | Dispatches the controller `@Action(name)` with `argument` |
| `exit` | — | Pops the current frame; root behaviour per §5.9 |
| `cancel` | — | Drops all frames and restarts the root; the session scope survives |

12.2. `invoke` resolution:
- Handlers are looked up in the current scenario's controller first, then in the generic controller.
- An action that cannot be resolved at runtime yields the generic error toast and a diagnostic (§5.10).
- Legacy fallback: a missing `prefix:suffix` resolves a handler named `prefix`. New documents MUST use `name: prefix, argument: suffix`.

12.3. **Counters.** Actions have no `count` key, and there is no counting SPI. A counter on a button or a field has one canonical form:
- a render-time `load` provider (§4.3) puts the number into the overlay, for example `tasks.active.count`;
- a button shows it through `textKey` + `args: [ { ref: <key> } ]` (§11); a field shows it through `field.source` (§10.4) or label `args`.

`count` on any action is rejected at load with `<path> has unknown field: count` (§2.4, §17).

> Implementation status: the baseline accepts `count: true` on `scenario` and `invoke` and appends ` (n)` from a `Countable` bean. The corpus does not use it.

12.4. Feedback on `invoke`. Feedback is emitted only on a successful invoke. Feedback returned by the controller overrides YAML feedback.

| `toast` key | Type | Required | Default |
|-------------|------|----------|---------|
| scalar form | message key | — | `type: info` |
| `message` / `messageKey` | key scalar or `{ text \| textKey }`; exactly one of the two keys | yes | — |
| `type` | `info` \| `success` \| `warning` \| `error` | no | `info` |
| `channel` | `inline` \| `bubble` \| `callback` | no | inline rendering |
| `ttl` | duration | no | 3s; ignored for `callback` |
| `persist` | boolean | no | `false` |

| `sticker` key | Type | Required | Default |
|---------------|------|----------|---------|
| scalar form | pool name | — | — |
| `pool` / `source` | exactly one | yes | — |
| `source` | `{ type: emoji, value }` \| `{ type: file, path }` | — | — |
| `ttl` | duration | no | 8s |

A duration is a non-negative integer (milliseconds) or a string matching `^(\d+)(ms|s|m|h)$` (case-insensitive).

## 13. Input

### 13.1 Mapping

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `type` | enum | yes | — | `text`, `number`, `date`, `time`, `date_time` (alias `datetime`), `choice`, `boolean`, `none` |
| `target` | identifier | unless `none` | — | Context key (§13.3, §13.5) |
| `source` | identifier or mapping | `choice` only, required there | — | §13.8 |
| `prompt` | resolvable text | no | — | Rejected for `none` |
| `default` | scalar | no | — | Adapter prefill only (§13.7) |
| `validation` | mapping | no | — | `text`, `number`, `date` only (§13.6) |
| `emptyState` | resolvable text | no | — | `choice` only |
| `pagination` | mapping | no | — | `choice` only (§13.9) |
| `details` | identifier or mapping | no | — | `choice` only (§13.10); excludes step `next` and `commit` |
| `commit` | non-blank identifier | no | — | §13.5 |

Errors:
- `Unsupported input type at <path>: <type>`
- `<path>.next is not supported; use step-level next instead`
- `<path>.target is required when type is not none`
- `<path>.source is required when type is choice`
- `<path>.<key> is supported only for input type choice`
- `<path>.prompt is not supported when type is none`
- `<path>.<key> is not supported for input type boolean` (`source`, `validation`, `emptyState`)
- `<path>.commit is not allowed when input.details is set`

### 13.2 Parsing and stored values

| Type | Accepted text | Stored Java value |
|------|---------------|-------------------|
| `text` | Any non-blank text, trimmed | `String` |
| `number` | Integer; embedded spaces ignored | `Long` |
| `date` | Day-first `d[sep]m[[sep]y]`. One separator from space `.` `-` `/`. Year optional (current year of the clock); 00–49 → 20xx, 50–99 → 19xx. | `LocalDate` |
| `time` | `H`, `H:mm`, `H.mm` | `LocalTime` |
| `date_time` | date, space, time | `LocalDateTime` |
| `choice` | A value of the currently valid option set | `String` |
| `boolean` | `"true"` / `"false"` | `Boolean` |

Text-input outcomes:
- Blank text input leaves state unchanged.
- A parse failure emits an error toast with the resolved `scenario.input.parse-error` text (fallback `Invalid input`) (§5.10).
- A validation failure emits an error toast with the resolved validation key (for example `scenario.input.validation.text.maxLength`).

> Implementation status: the baseline stores these texts in global `error.message` (the validation key unresolved) and resets it to `""` on an accepted text input.

Choice and boolean outcomes: a value outside the valid set is ignored, and the step re-renders.

For a stored `text` input, the engine also writes `<target>.entities` into the same scope as `target`. It holds the adapter-supplied entity JSON or an empty string.

### 13.3 Filled values and interaction mode

13.3.1. A key is *filled* when its resolved value (§14.2) is non-null and its string form is non-blank. Resolution takes the first scope that *contains* the key, so a blank value in a nearer scope makes the key not filled, even when a farther scope holds a filled value.

> Implementation status: the baseline has two scopes, local and global. `ContextHelper.isFilled` checks whether the local value is filled and, if not, whether the global value is filled. It uses this for interaction mode, filled-input skip, `hideWhenEmpty`, prefill selection, and single-option auto-select. Value reads and `visibleWhen` already use first-contains resolution.

13.3.2. Interaction mode:

| Condition | Mode |
|-----------|------|
| Input of type `text`, `number`, `date`, `time`, `date_time` whose target is awaiting | `INPUT` |
| Input of type `choice`, `boolean` whose target is awaiting | `CHOICE` |
| Otherwise | `COMMAND` |

A target is *awaiting* when either:
- the input declares `commit`, or
- the input declares no `commit` and its target is not filled.

Events that do not match the current mode are ignored.

### 13.4 Filled-input skip

On enter (§5.1, phase 3), the engine leaves the step by `next` without rendering when ALL of the following hold:
- `input` is declared, its type is not `none`, and it declares no `commit`;
- step `next` is declared;
- `target` is filled (§13.3.1).

### 13.5 Buffered input (`commit`)

13.5.1. `commit` names a controller `@Action`, resolved like `invoke` (§12.2). Bootstrap MUST fail when it is not resolvable: `Commit action not found: name=<name> scenario=<id> step=<step>`.

13.5.2. **Typed value parameter.** A commit handler MUST declare exactly one value parameter, whose type is determined by the input type:

| `input.type` | Value parameter type |
|--------------|----------------------|
| `text` | `String` (trimmed) |
| `number` | `Long` |
| `date` | `LocalDate` |
| `time` | `LocalTime` |
| `date_time` / `datetime` | `LocalDateTime` |
| `choice` | `String` (selected option value). With `source.enum`, the enum type is also accepted; the value is converted by constant name |
| `boolean` | `Boolean` |

```java
@Action("apply-title") ControllerResult onTitle(String value)
@Action("apply-due")   ControllerResult onDue(LocalDate value)
```

Rules:
- The value parameter MAY be combined with the other parameters `@Action` handlers accept, such as `ControllerContext`.
- Bootstrap MUST fail when the handler has no value parameter, when it has more than one, or when the parameter type does not match the table.
- An action with a value parameter MUST NOT be referenced by `invoke`, which has no value to supply. Bootstrap MUST fail.
- `commit` on `type: none` MUST be rejected at load, because no event can supply a value.
- A commit handler receives only the value. Text entities of a `text` input are not passed and are not written (§13.5.3). Passing them is a possible future extension.

13.5.3. When an input value is accepted on a step with `commit`:

1. The value MUST NOT be written to `target` or to `<target>.entities`.
2. The commit handler is invoked with the value as its value parameter.
3. The result is applied:
   - `STAY`: any patch is applied, then the step advances (§5.5). Without `next`, the step stays and prompts again.
   - Any other kind (goto, call, complete, exit): applied as for `invoke`. `next` is not followed.
   - For `STAY` and the other non-`FAIL` kinds, the toast and sticker of the result are applied as for `invoke` (§12.4).
   - `FAIL`: the error toast is emitted (§5.10), and the user stays on the step.

13.5.4. Other rules for `commit` inputs:
- `target` is REQUIRED. It is the source of the current value that the adapter shows as the prefill (§13.7), and it addresses `ChoiceInput` events. The engine never writes it for a `commit` input. A controller MAY update it, for example from the commit handler's patch.
- Single-option auto-selection (§13.8.4) MUST NOT apply.
- `commit` MUST NOT be combined with `details`.

### 13.6 Validation

| Type | Keys | Constraints |
|------|------|-------------|
| `text` | `minLength`, `maxLength` | Non-negative counts; `min ≤ max` |
| `number` | `min`, `max` | Bounds; `min ≤ max` |
| `date` | `minDate`, `maxDate` | Quoted `"today"` or signed `"±N[dmy]"`; inclusive; resolved against the runtime clock |

The mapping MUST NOT be empty.

Errors:
- `validation is not supported for input type <TYPE> at <path>`
- `Unknown validation key at <path>: <key>`
- `<path>.minLength must not be greater than maxLength`
- `<path>.min must not be greater than max`
- `<path> has invalid date boundary expression: <token>`

An unquoted calendar date is reported with the expected forms.

### 13.7 Default (prefill)

`default` populates the adapter-facing initial value only. It is never submitted and never written. A filled `target` takes precedence as the initial value.

For `date`, `default` is either:
- a boundary expression (`today`, `+7d`, …), or
- a quoted ISO date.

For other types, `default` is any string, number, or boolean.

### 13.8 Choice sources

13.8.1. Provider:
- `source: <id>` names a registered `ChoiceProvider`. The id MUST be registered at bootstrap and at hot deploy.
- Runtime error: `No ChoiceProvider registered for source=<id> at scenario <s> step <st>; known sources: [...]`.

13.8.2. Enum:

```yaml
source: { enum: com.example.Level, values: [LOW, HIGH], textKeyPattern: "task.level.{lower}" }
```

| Key | Type | Required | Default | Constraints |
|-----|------|----------|---------|-------------|
| `enum` | fully-qualified class name | yes | — | MUST be an enum on the engine classpath |
| `values` | non-empty list of constant names | no | all constants in declaration order | Order is preserved |
| `textKeyPattern` | non-blank string | no | `<package>/<SimpleName>.<NAME>` | `{name}` → constant name; `{lower}` → lower-case name. Quote the value inside a flow mapping (`{ … }`), where `{` starts a nested mapping |

- Option value: the constant name.
- Option label: the resulting key.

Errors:
- `Choice enum class not found: <class>`
- `Choice source class is not an enum: <class>`
- `Unknown enum constant <name> for <class>`
- `<path> has unknown field: <key>`

13.8.3. Static options:

```yaml
source: { options: [ { value: CHILD, textKey: role.child }, { value: ADULT, text: "Adult" } ] }
```

Each entry is `{ value, text | textKey }`:
- `value` is a non-blank identifier.
- Exactly one of `text` and `textKey` is required.
- The list MUST NOT be empty.

General choice-source rules:
- `enum` and `options` are mutually exclusive: `<path> must not contain both enum and options`, `<path> mapping requires enum or options`.
- Option values MUST be non-null and unique. Otherwise: `Choice source <src> returned an ambiguous option value <v> at scenario <s> step <st>; option values must be non-null and unique`.
- An empty option list renders `emptyState`.

13.8.4. With exactly one option, the engine auto-selects it when ALL of the following hold:
- `prompt`, `pagination`, and `details` are absent;
- `commit` is absent;
- the target is not filled.

### 13.9 Pagination

| Key | Type | Required | Default |
|-----|------|----------|---------|
| `page` | non-blank identifier | yes | — |
| `pageSizeKey` | non-blank identifier | no | `list.pageSize` |
| `first`, `prev`, `next`, `last` | resolvable text | yes | — |
| `inactiveLabel` | resolvable text | no | `nav.no_page` |

Rules:
- `page` is a `step` scope key holding a zero-based index. `<page>.current` (one-based) and `<page>.total` are written into the overlay at render (§14.3).
- A missing or invalid page size falls back to 5.
- The total comes from `ChoiceOptionsResolver.count`.

> Implementation status: the baseline keeps the page key, `.current`, and `.total` in the global context; a page key in the local context blocks paging.

### 13.10 Details

`details: <scenario>` or `{ scenario, as?, in?, header? }`.

| Key | Type | Default | Meaning |
|-----|------|---------|---------|
| `scenario` | non-blank identifier | — | Child scenario |
| `as` | non-blank identifier | input `target` | Key of the selected value in the child's `scenario` scope |
| `in` | list of non-blank identifiers | `[]` | Additional keys copied into the child (§5.7.1) |
| `header` | `{ inherit: boolean }` | `inherit: false` | §6.3 |

After a valid selection, the engine calls the child and writes the selected value into the child's `scenario` scope under `as` (§5.7.1). The value is NOT written into any scope of the calling frame, so the list keeps its interaction mode after the return.

> Implementation status: the baseline loads `as` and accepts deprecated `globalTarget` with a load-time warning; both keys on the same `details` block are rejected. After selection the child `scenario` scope is seeded under `as` (or legacy `globalTarget`) or the input `target`. `globalTarget` is rejected in DSL 2.1 (§17). `details.in` is not loaded yet.

`details` excludes step `next` and `commit`.

### 13.11 Boolean

Built-in two-option choice. Option values are `"true"` and `"false"`, labelled `nav.yes` and `nav.no`. The stored value is a `Boolean`.

## 14. Context and state

A session keeps data in three persisted scopes and one render-time layer. The model follows the process variables of Camunda 7. Public English context and scope rules are in the [Scenario DSL reference](../scenario-dsl.md) and [Controllers](../controllers.md).

| Scope | Belongs to | Lifetime | Holds |
|-------|-----------|----------|-------|
| overlay | frame, one dispatch | one render; never persisted | `load` output (§4.3); `<page>.current` / `.total` |
| `step` | the current step of a frame | from entering the step (§5.1) until it is left (§5.6); survives a call and the return | screen state: tab, filter, page, `__ui.visible.*` |
| `scenario` | frame | from push to pop | the pass: entered values, drafts, the current object passed in (§5.7.1) |
| `session` | session (`instanceId`) | until the session ends (§5.9) | who and in what context: user, role, family, session settings |

Rules:
- A child frame does not see the `step` and `scenario` scopes of its caller. Data crosses frames only through the in-mapping (§5.7.1) and `complete(data)` (§5.7.3). Inherited header rows read the ancestor frame without copying it (§6.3).
- The `session` scope MUST NOT carry the current object of a scenario (for example `task.id`). Pass it to the child with `in`, `details.as`, or `call(id).with(…)`.
- A document never writes a scope (§1.2). The engine writes input targets (§5.3) and the keys of §14.3. Controllers write through results (API §7).

14.1. **State.** Runtime state is a stack of frames plus the session scope. A frame holds the scenario id, the step id, the step scope, the scenario scope, the calling step id, the step-entered flag, and the header-inherit flag. The state is persisted through `ScenarioStore` under the runtime `instanceId` with typed values (§14.6).

14.2. **Reads.** A key is taken from the first scope that *contains* it, even when the contained value is blank:

| Reader | Order |
|--------|-------|
| Render-time reads: text `ref` arguments, `field.source`, `markdown.ref`, `visibleWhen`, `hideWhenEmpty`, button `args`, and the context of `ChoiceProvider` during the render | overlay → `step` → `scenario` → `session` |
| Controller handlers, loaders, interaction mode (§13.3), filled-input skip (§13.4), prefill (§13.7), single-option auto-select (§13.8), the in-mapping (§5.7.1) | `step` → `scenario` → `session` |

**One read rule.** Value reads and presence tests resolve keys the same way. A key is filled when its resolved value is non-null and non-blank. A blank value in a nearer scope hides a filled value in a farther one; to expose the farther value, a controller removes the nearer key with `unset` (API §7).

The overlay is visible only to render-time readers. Controller handlers (`@OnStepEnter`, `@OnStepExit`, `@OnReturn`, `@Action`, commit handlers) do not see it.

14.3. **Reserved and engine-written keys.**

| Key | Scope | Writer | Meaning |
|-----|-------|--------|---------|
| `__ui.visible.<id>` | `step` | controller | `Boolean` visibility override (§7.2.2) |
| input `target` (without `commit`) | write rule (§14.4) | engine | Accepted input value (§5.3) |
| `<target>.entities` | scope of `target` | engine | Entity JSON of a stored text input; read by `valueStyle: quote` |
| pagination `page` key | `step` | engine, controller | Zero-based page index (§13.9) |
| `<page>.current`, `<page>.total` | overlay | engine | One-based current page and page count |
| `details` selected value | child `scenario` | engine | Under `details.as` (§13.10) |
| `list.pageSize` (or `pageSizeKey`) | any | host | Page size |

`error.message` is not reserved and not written by the engine (§5.10).

14.4. **Writes.**
- `set(key, value)` writes into the nearest scope of the current frame that already contains the key (`step` → `scenario` → `session`). When no scope contains it, the key goes to its declared scope (§14.5), or to `scenario` when it is not declared. A new key is never created in `session` implicitly.
- `setStep`, `setScenario`, `setSession` write into exactly that scope. `unset(key)` removes the key from the nearest scope that contains it.
- Writes of a result are applied by its kind:

| Result | `step` writes | `scenario` writes | `session` writes |
|--------|---------------|-------------------|------------------|
| `stay` | current step | current frame | session |
| `gotoStep(x)`, or `next` after a commit | step `x`, after the left step's scope is cleared | current frame | session |
| `call(child)` | calling step (suspended) | calling frame | session |
| `complete`, `exit` | runtime error | runtime error | session |

The runtime error is `Patch on a frame that is being removed at scenario <id> step <step>; use complete(data) or setSession`.

14.5. **Declarations.** A key MAY be declared in Java as a `ContextKey<T>` with a scope and a type (API §7.2). The engine discovers the declarations at startup by scanning the application's packages for `static final ContextKey` fields (API §7.2). A declared key is written only with a value of its type, otherwise `IllegalArgumentException`: `Context key <name> expects <type>, got <class>`. Two declarations of one name with a different scope or type are a load error: `Context key <name> declared with conflicting scope or type: <a>, <b>`. Declaration is optional in 2.1; undeclared keys follow §14.4.

> Implementation status: declarations become mandatory before 1.0.

14.6. **Persistence.** A context value MUST be one of: `String`, `Boolean`, `Integer`, `Long`, `Double`, `BigDecimal`, `LocalDate`, `LocalTime`, `LocalDateTime`, `Instant`, an `enum`, or a `List` or `Map<String, …>` of these. Writing another type fails at the write: `IllegalArgumentException`: `Unsupported context value type <class> for key <key>`. The engine encodes each value with its type (`ContextCodec`, API §7.4), so a store returns the same Java types it was given.

14.7. A persisted step id that no longer exists in the definition is a runtime error: `Unknown step <id> in scenario <s>; persisted state no longer matches the definition and the host must clear it`.

> Implementation status: the baseline has two scopes, a frame-local context and a session-wide global context, and no step scope. The engine writes the page keys and the `details` selection into the global context. Header inheritance copies the parent local context. Patches cannot remove keys. `FileScenarioStore` uses a plain Jackson `ObjectMapper` and does not preserve value types. There are no declarations and no type checks.

## 15. Bootstrap validation

The following MUST fail before a definition is published (startup or hot deploy). A failed hot deploy MUST leave the previous definition serving.

| Check | Error |
|-------|-------|
| Controller id ≠ scenario `id` | load error |
| Choice `source` provider not registered | load error |
| `load` name not registered | `Load not found: name=<n> scenario=<s> step=<st>` |
| `commit` action not resolvable | `Commit action not found: name=<n> scenario=<s> step=<st>` |
| Commit handler without exactly one value parameter of the type in §13.5.2; value-parameter action referenced by `invoke` | load error (message to be defined) |
| `call.id` not registered (after all contributors are registered) | load error |
| A row or button declares both `visible` and `visibleWhen` (§7.2.2) | `<path> declares both visible and visibleWhen; use one of them` |
| Two `ContextKey` declarations of one name with a different scope or type (§14.5) | `Context key <name> declared with conflicting scope or type: <a>, <b>` |
| Model validation of programmatic definitions (blank id/start, dangling `start`/`next`/`goto`, toast placeholder limits, misplaced `button`/`poll`/`quiz`, `next` with `details`) | load error |

> Implementation status: hot deploy runs the same checks as startup, including `load` names, `commit` action resolution, commit handler signatures, and rejecting `invoke` of value-parameter handlers.

## 16. Runtime error summary

| Condition | Class | Message pattern |
|-----------|-------|-----------------|
| `goto` to an unknown step (programmatic or hot-deployed definition) | `ScenarioRuntimeException` | `Unknown step: <id> in scenario <s>` |
| Unknown persisted step | `ScenarioRuntimeException` | §14.7 |
| Transition, skip, or call-depth bound exceeded | `ScenarioRuntimeException` | §5.8 |
| Unregistered or ambiguous choice source | `ScenarioRuntimeException` | §13.8 |
| Patch on a frame that is being removed | `ScenarioRuntimeException` | §14.4 |
| Undeclared key in `complete(data)` | `ScenarioRuntimeException` | §5.7.3 |
| Unsupported context value type; value not matching its `ContextKey` type | `IllegalArgumentException` | §14.5, §14.6 |
| Non-Boolean visibility override | `IllegalStateException` | §7.2.2 |
| `CallbackInput` without action | `IllegalArgumentException` | `CallbackInput carries no action at <location>; ...` |
| Loader exception | — (toast) | Generic error toast and diagnostics (§4.3.5, §5.10) |
| Unresolvable `invoke`/`commit` action | — (toast) | Generic error toast and diagnostics (§5.10) |

## 17. Rejected constructs

A 2.1 loader MUST reject the following keys and forms. None of them is part of the DSL.

| Construct | Load error | 2.1 equivalent |
|-----------|------------|----------------|
| step `nextBy` | `<path> has unknown field: nextBy` | `input.commit` handler returning `gotoStep` (§13.5) |
| action `type: set` | `<path> has unknown action type: set` | `type: invoke`, handler returning `stay()` with a patch (§4.3.6) |
| step `clear` | `<path> has unknown field: clear` | `@OnStepEnter` returning `stay()` with a patch (§5.1) |
| `visibleWhen` `eq` / `neq` / `isTrue` / `isFalse` | `<path> has unknown key: <operator>` | `__ui.visible.<id>` via `VisibilityPatch`, or a presence key (§7.2) |
| `visibleWhen.key` | `<path> has unknown key: key` | `{ filled: <key> }` / `{ empty: <key> }` (§7.2.1) |
| `visible` together with `visibleWhen` on one row or button | `<path> declares both visible and visibleWhen; use one of them` | Keep one of them (§7.2.2) |
| `text` item in an action row | `text items are not allowed in actions at <path>` | Remove it; put text in the body (§10.1) |
| `count` on an action (`scenario`, `invoke`) | `<path> has unknown field: count` | `load` provider writes the number to the overlay; the button shows it with `textKey` + `args: [ { ref: <key> } ]` (§12.3) |
| `details.globalTarget` | `<path> has unknown field: globalTarget` | `details.as` (§13.10); never write the selection into `session` |
| `load` mapping | `<path> must be a string` | `load: <name>` (§4.3) |
| `button.command` | `<path>.command is not supported; use action` | `button.action` (§11) |

> Implementation status: step `nextBy`, step `clear`, and action `type: set` are rejected at load (issue #6). `visibleWhen` `eq` / `neq` / `isTrue` / `isFalse` are rejected at load. The baseline still accepts the other rows in this table except `button.command` and the rejected value operators.

## 18. Versioning

18.1. The DSL version changes when accepted YAML, defaults, or stable runtime semantics change. An additive change MAY raise the minor version; any other change ships notes in `CHANGELOG.md`.

18.2. History:

| Version | Change |
|---------|--------|
| 2.2 | Draft target formerly labeled 2.1. Whole-string format on emptyState and pagination labels is part of implemented 2.1, not a 2.2 delta. |
| 2.1 | `format` on `text`, `message`, `input.prompt`; `field.valueStyle` (default `plain`); `visibleWhen` (`filled`/`empty`); render-time `load`; buffered `input.commit` with a typed parameter; choice `source.enum`/`source.options`; user-facing errors as toasts, `error.message` not written; action `count` and the `Countable` SPI removed; context model with `step`, `scenario`, and `session` scopes, `in` / `details.as` mappings, return without re-enter, typed persistence (#11). |
| 2.0 | Strict YAML: unknown and repeated keys, non-string identifiers, quoted or fractional numbers, unquoted date boundaries rejected; `goto` validated at load; pinned loader limits. |
| 1.7 | Inline markup; `quote` and `pre` items. |

18.3. Stable contracts:
- the YAML shapes and defaults of this specification;
- typed actions;
- flat keys, read as defined in §14.2;
- load-time fragment expansion;
- scenario-scoped actions with generic fallback;
- the `InputEvent` → `EngineResult` boundary;
- fail-fast loading and bootstrap validation.

The colon-prefix invoke lookup is legacy and outside the stable contract.

## 19. Out of scope

The DSL has no conditions on values, expressions, loops, parallel branches, scripts, queries, or computed state. Navigation by value, state mutation, and business rules belong to controllers. Proposed extensions: see the DSL RFC (§0.6).

## Appendix A. Open questions

Resolved:
- Q1: typed commit parameter (§13.5.2).
- Q2: `target` required with `commit` (§13.5.4).
- Q3: `commit` on `type: none` is rejected (§13.5.2).
- Q4: `visibleWhen` operand form (§7.2.1).
- Q7: render-time `load` with no reload API (§4.3).
- Q8: removed constructs rejected (§17).
- Q11: `plain` default (§10.4).
- `field.boolean` bare `yes`/`no` keys are normalised (§2.6.1, §10.4).
- Q12: stable error codes deferred to the RFC.
- Q13: `nextBy` removed (rejected at load; issue #6).
- Q16: `error.message` is not part of 2.1 (§5.10).
- Q17: an action with a value parameter cannot be referenced by `invoke` (§13.5.2).
- Q18: render-time reads resolve overlay → `step` → `scenario` → `session` (§14.2). Loaders cannot override `target`, `<target>.entities`, or `__ui.*` (§4.3.4).
- Q5: one read rule for all readers, including presence tests. Resolution takes the first source that *contains* the key, so a blank value in a nearer scope hides a filled one in a farther scope (§13.3.1, §14.2). This fixes finding #1 of issue #11; the baseline differs.
- Q6: declaring both `visible` and `visibleWhen` on one row or button is a load error (§7.2.2, §15, §17).
- Q19: the overlay is visible to render-time readers, including `ChoiceProvider` during the render, and invisible to controller handlers (§14.2).
- Action `count` and the `Countable` SPI are removed; counters come from a `load` provider and button `args` (§12.3, §17).

- Q9: hot deploy MUST run the startup checks of §15. Fact: the baseline hot deploy does not validate `load` and `commit` names (§15).
- Q10: enum sources are validated at startup and at hot deploy (fact, `ChoiceSourceValidator` → `EnumChoiceSources.validate`).
- Q15: inert `text` in action rows is rejected at load (§10.1, §17).
- Q20: the generic error toast uses key `scenario.error.generic` with English fallback; hosts localise it (§5.10).
- Q21: a commit handler for a choice over `source.enum` MAY take the enum type; `String` remains valid (§13.5.2).
- Q22: a commit handler receives only the value; no entities in 2.1 (§13.5.2).
- Q23: inherited header rows read their ancestor frame's overlay (§4.3.3, §6.3).

Context model (accepted):
- Q24: resolved by scoping. A `details` selection is written only into the child (§13.10), so the list never reads it back. `globalTarget` is rejected (§17).
- Keys are declared in Java with `ContextKey<T>`, optional in 2.1, mandatory by 1.0 (§14.5).
- `step` writes of a navigating result land in the target step (§14.4).
- `EXITED` from a pure call step exits the caller too (§5.7.2).
- The current object is passed explicitly into children; it is not kept in `session` (§14).
- A call suspends the step and does not dispatch `@OnStepExit` (§5.6, §5.7.1).
- `withLocal`, `withGlobal`, and `globalTarget` are removed without aliases (§17, API §14).

No open questions remain.

## Appendix B. Implementation status index

| § | Target behaviour | Baseline |
|---|------------------|----------|
| 4.3 | `load` is scalar only; runs on every render; side-effect free; memoized per dispatch; non-persisted overlay; failure → toast and diagnostics | Runs once on enter, before `@OnStepEnter`; writes to the global or local context and persists; failure → `error.message` and the enter hook is skipped; `{name, scope}` form accepted |
| 5.1 | Enter = `@OnStepEnter` only; enter `FAIL` → toast | `clear` and `load` run first; `FAIL` → `error.message` |
| 5.10 | User-facing errors are toasts; generic toast for exceptions; no `error.message` | `error.message` written; no toast on `FAIL` |
| 7.2.1 | `{ filled: <key> }` / `{ empty: <key> }` only | `{ key, filled\|empty: boolean }`; `false` selects the opposite presence test; null means `true` and warns; `eq`/`neq`/`isTrue`/`isFalse` rejected at load |
| 7.2.2 | `visible` + `visibleWhen` on one element is a load error | Accepted; `visibleWhen` wins |
| 5.6 | A call suspends the step; no `@OnStepExit` | Exit hook runs before a call and may veto it |
| 5.7 | Return resumes the calling step; `@OnReturn`; defaults per step kind; `in`; declared `returns` | Calling step re-entered; data merged into local; patches on `complete`/`exit` lost; YAML `in:` implemented; declared `returns` not implemented |
| 6.3 | Inherited header rows read the ancestor frame (overlay, step, scenario); nothing copied | Parent local context copied; no overlay |
| 10.1 | `text` in action rows rejected | Accepted; renders nothing |
| 12.3 | `count` on actions rejected; no `Countable` | `count: true` accepted on `scenario`/`invoke`; `Countable` appends ` (n)` |
| 13.5.3 | Commit-result toast/sticker applied as for `invoke` | Implemented |
| 10.4 | `valueStyle` default `plain`; labels parsed only for non-plain styles | Default `plain`; labels parsed only when the style is not `plain` |
| 13.2 | Parse and validation errors → toast | `error.message` written and reset on accepted text |
| 13.3 | A `commit` input is always awaiting; *filled* uses the §14.2 resolution | Implemented |
| 13.4 | Skip only for inputs without `commit` | Implemented (no skip for `commit`) |
| 13.5 | Buffered: value not written; typed value parameter; signature checks at bootstrap; no `commit` on `none` | Implemented |
| 13.8.4 | No auto-select with `commit` | Implemented |
| 13.9 | Page key in `step`; `.current`/`.total` in the overlay | All three in global |
| 13.10 | `details.as`; selection written only into the child | `globalTarget`; selection written to global; parent target set to `""` |
| 14 | `step` / `scenario` / `session` scopes; write rule; `unset`; declarations; typed persistence | `local` / `global`; no removal; no types |
| 14.2 | Overlay → `step` → `scenario` → `session`; one first-contains rule for all readers, including presence tests | No overlay; two scopes; presence tests other than `visibleWhen` use first-filled |
| 15 | Hot deploy runs all startup checks | Implemented (includes `load`/`commit` and signatures) |
| 17 | Removed constructs rejected at load | Accepted |
