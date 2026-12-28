# Loom Scenario Engine — Controller API 2.1

Java-side companion to the [Loom Scenario DSL 2.2 draft](scenario-dsl-2.2.md) (hereafter "the spec"). It defines the contract between scenario documents and application code: annotations, handler signatures, results, contexts, choice providers, loaders, and commit handlers.

## 0. Conventions

0.1. The key words MUST, MUST NOT, SHOULD, and MAY are normative.

0.2. The spec is authoritative for YAML shapes, defaults, and load errors. This document is authoritative for Java signatures and their runtime effects. On conflict about YAML, the spec wins.

0.3. Status markers. Every rule, table row, or API item carries one marker:

| Marker | Meaning |
|--------|---------|
| **[CURRENT]** | Exists in the engine today (baseline `telegram-message-formatting`, 7c6906c) |
| **[TARGET]** | Required by 2.1, not yet implemented |
| **[REMOVED]** | Exists today, not part of 2.1 |

A [CURRENT] item stays valid in 2.1 unless a [TARGET] item next to it replaces it.

0.4. Package root: `online.digitilius.loom.engine` (abbreviated `…`). Source references name the class that implements a rule.

0.5. Types marked `@InternalApi` (CLASS retention) are public for wiring only and are outside the stable contract. Applications MUST NOT depend on them. Examples: `ScenarioHandlerRegistry`, `HandlerMethodSupport`, `ContextHelper`.

## 1. Controllers

1.1. **[CURRENT]** A controller is a Spring bean annotated `@ScenarioController`. The annotation is a `@Component` stereotype, so no further annotation is required. The bean name is derived by Spring from the class, not from the scenario id.

1.2. **[CURRENT]** A non-generic controller:
- MUST declare a non-blank `id`;
- MUST carry `@ScenarioDescriptor` naming the YAML resource;
- MUST have `id` equal to the YAML root `id` (spec §3).

1.3. **[CURRENT]** A generic controller (`generic = true`) needs no descriptor and no `id`. It supplies fallback handlers for every scenario (§3.6). At most one generic controller MAY exist.

1.4. **[CURRENT]** Annotations are looked up with `AnnotationUtils.findAnnotation`, so a controller annotation on a superclass applies (`@ScenarioController` and `@ScenarioDescriptor` are `@Inherited`), and Spring proxies are unwrapped.

1.5. **[CURRENT]** Programmatic registration. A bean implementing `….bootstrap.ScenarioDefinitionContributor` receives `contribute(ScenarioRegistrationContext)` during bootstrap, before the registries are frozen. Contributors run in Spring order. The context offers:

| Method | Effect |
|--------|--------|
| `register(ScenarioDefinition)` | Registers a definition served by the generic controller |
| `register(ScenarioDefinition, Object controller)` | Registers a definition with its controller |
| `registerGeneric(Object controller)` | Registers the generic controller |
| `controllers()` | Read access to registered controllers |

1.6. **[CURRENT]** Hot deploy. `….bootstrap.ScenarioHotDeployer` replaces a definition at runtime: `parse(yaml)`, `deployYaml(yaml)`, `deploy(definition)`, `deploy(definition, controller)`. The last form also replaces the controller and re-indexes its handlers. The checks run on hot deploy are listed in §13.3.

## 2. Annotation reference

| Annotation | Target | Attributes | Allowed on | Bootstrap checks (error text) | Status |
|------------|--------|-----------|------------|-------------------------------|--------|
| `@ScenarioController` | TYPE; `@Inherited`; meta `@Component` | `id` (default `""`), `generic` (default `false`), `returns` (default `{}`) | Spring bean class | `@ScenarioController id must not be blank on <class>`; `Scenario id mismatch for <class>: controller id='<c>', yaml id='<y>'`; `Only one @ScenarioController(generic = true) is allowed`; `@ScenarioController returns must not be blank on <class>` | [CURRENT] |
| `@ScenarioDescriptor` | TYPE; `@Inherited` | `value` / `path`, `@AliasFor` each other; a non-blank `path` wins | Non-generic controller | `Missing @ScenarioDescriptor on controller <class>` | [CURRENT] |
| `@OnStepEnter` | METHOD | `value`: step id | Controller method | Signature (§3.3); `Duplicate @OnStepEnter for scenario <id> step <step>` | [CURRENT] |
| `@OnStepExit` | METHOD | `value`: step id | Controller method | Signature (§3.3); `Duplicate @OnStepExit for scenario <id> step <step>` | [CURRENT] |
| `@OnReturn` | METHOD | `step` (default `""` = any), `from` (child scenario id, default `""` = any) | Controller method | Signature (§3.3, plus `ReturnContext`); `Duplicate @OnReturn for scenario <id> step <step> from <child>` | [TARGET] |
| `@ScenarioController.returns` | attribute | `String[]`, default `{}` = open contract | Non-generic controller | `@ScenarioController returns must not be blank on <class>`; runtime: `Scenario <id> returned undeclared key <key>; declared: [<keys>]` (spec §5.7.3); ignored when `generic = true` | [CURRENT] |
| `@Action` | METHOD | `value`: action name | Controller method | Signature (§3.3); `Duplicate @Action for scenario <id> action <name>` | [CURRENT] |
| `@Action` with a value parameter | METHOD | as above | Commit handler | §11.2 | [TARGET] |
| `@ScenarioLoad` | METHOD | `value`: loader name | Any Spring bean method | `@ScenarioLoad value must not be blank on <class>#<method>`; `Duplicate @ScenarioLoad name: <name>`; `Loader <class>#<method> must accept LoaderContext`; `Loader <class>#<method> must return Map` | [CURRENT] |
| `@ChoiceSource` | TYPE; NOT `@Inherited` | `value`: provider id | Spring bean implementing `ChoiceProvider` | `Bean annotated with @ChoiceSource must implement ChoiceProvider: <class>`; `@ChoiceSource value must not be blank on <class>`; `Duplicate @ChoiceSource name: <id>`; `Duplicate @ChoiceSource registration: <id>` | [CURRENT] |
| `@InternalApi` | TYPE, METHOD, CONSTRUCTOR, FIELD; CLASS retention | — | Engine types | — | [CURRENT] |

Notes:
- **[CURRENT]** The Javadoc of `@ScenarioLoad` states that it "loads data when a scenario step is entered". **[TARGET]** It MUST describe a render-time provider (§10.2).
- **[CURRENT]** A step id in `@OnStepEnter` or `@OnStepExit` must name a step declared in the scenario YAML; bootstrap and hot deploy fail otherwise. A generic controller (`"*"`) is not checked. An action id in `@Action` is not checked against the YAML; a handler for an unknown action is never invoked and is not an error.

## 3. Handler methods

3.1. **[CURRENT]** Handler kinds:

| Kind | Annotation | Lookup key | Invoked |
|------|-----------|-----------|---------|
| Enter hook | `@OnStepEnter(step)` | scenario id + step id | Spec §5.1 |
| Exit hook | `@OnStepExit(step)` | scenario id + step id | Spec §5.6, on every transition leaving the step. **[CURRENT]** also before a call. **[TARGET]** not on a call: the step is suspended (spec §5.7.1) |
| Return hook | `@OnReturn(step, from)` | scenario id + step + child id | **[TARGET]** Spec §5.7.2, when a child frame returns to the calling step. The most specific match wins: `step`+`from`, then `from`, then `step`, then neither |
| Action handler | `@Action(name)` | scenario id + action name | Button `type: invoke` (spec §12.2) and `input.commit` (spec §13.5) |

3.2. **[CURRENT]** Discovery (`ScenarioHandlerIndexBuilder`):
- The user class (proxy-unwrapped), its superclasses, and all implemented interfaces (`default` methods) are scanned.
- Synthetic methods are skipped.
- When an annotated method is overridden, the most-derived annotated declaration is indexed and the most specific override is invoked.
- Methods are made accessible reflectively; visibility modifiers do not matter.
- Two methods with the same lookup key in one controller fail bootstrap (§2).

3.3. **[CURRENT]** Signature (`HandlerMethodSupport.validate`):
- Parameters MAY be any subset of the types in §3.4, in any order, each at most once.
- The return type MUST be `ControllerResult` or `void`.

Errors:
- `Handler <class>#<method> has unsupported parameter type <type>; allowed: …`
- `Handler <class>#<method> declares duplicate parameter type <type>`
- `Handler <class>#<method> declares parameter type ActionInvocation without @Action; step enter and exit handlers never receive an action`
- `Handler <class>#<method> must return ControllerResult or void`

3.4. **[CURRENT]** Parameter binding:

| Parameter type | Bound value | Enter / exit | Action |
|----------------|-------------|--------------|--------|
| `ControllerContext` | §6 | yes | yes |
| `ScenarioContext` | Read-only view of the current frame (§7.1) | yes | yes |
| `ActionInvocation` | `record ActionInvocation(String name, String argument)`; `argument` is the YAML `argument`, or `null` | not allowed | yes |
| `ScenarioAdapterContext` | Host context: `renderContext()`, `runtimeContext()` | yes | yes |

A commit handler additionally declares exactly one value parameter (§11.2).

3.4a. **[TARGET]** `ReturnContext` extends the `ControllerContext` members with `from()` (child scenario id), `outcome()` (`ReturnOutcome.COMPLETED` | `EXITED`), and `data()` (the `complete(data)` map, empty for `EXITED`). It is bound only in `@OnReturn` handlers. The handler's result is applied as for `@Action`; the data is not written anywhere unless the handler writes it.

```java
@OnReturn(step = "list", from = "task-details")
ControllerResult afterDetails(ReturnContext ctx) {
    if (ctx.outcome() == ReturnOutcome.COMPLETED && Boolean.TRUE.equals(ctx.data().get("task.deleted"))) {
        return ctx.stay().withToast(Toast.success("task.deleted"));
    }
    return ctx.stay();                       // re-render; the loader recomputes the overlay
}
```

3.5. **[CURRENT]** Return values: `void`, `null`, or any non-`ControllerResult` value is treated as `stay()`.

3.6. **[CURRENT]** Resolution (`ScenarioHandlerRegistry`):
1. Handlers of the current scenario are consulted first, then those of the generic controller (registered under scenario id `*`).
2. For actions only: when no exact name matches and the name contains `:` at a position > 0, the prefix before the first `:` is looked up. This legacy fallback is outside the stable contract (spec §12.2, §18.3).
3. A missing enter or exit hook yields `stay()`.

3.7. Missing action at runtime:
- **[CURRENT]** The dispatcher returns `ControllerResult.fail("unknown action: <name>")`.
- **[TARGET]** A generic error toast and a diagnostic log entry (spec §5.10, §16). The action name MUST NOT be shown to the user.

3.8. Handler exceptions (`ScenarioControllerDispatcher`):
- **[CURRENT]** An `Error` thrown by the handler is rethrown unchanged.
- **[CURRENT]** A non-invocable method (`IllegalAccessException`) raises `ScenarioRuntimeException`: `Handler <class>#<method> is not accessible`.
- **[CURRENT]** Any other exception becomes `ControllerResult.fail("Handler <class>#<method> failed: <message or exception simple name>", cause)`. The engine does not log the cause; `failCause()` is not read anywhere in the engine.
- **[TARGET]** Any other exception produces the generic error toast; the exception MUST be logged with its cause; the text MUST NOT reach the user (spec §5.10). §12 defines the full error model.

3.9. **[CURRENT]** Contexts handed to handlers are immutable. A handler changes state only through the patches of its result (§7).

## 4. `ControllerResult`

4.1. **[CURRENT]** `record ControllerResult(Kind kind, String target, Map completeData, String failMessage, Map globalPatch, Map localPatch, Toast toast, Sticker sticker, Throwable failCause)`. Maps are defensively copied with `Map.copyOf`; null keys and null values are rejected with `NullPointerException`.

4.2. Kinds and factories:

| Kind | Factory | Effect | Status |
|------|---------|--------|--------|
| `STAY` | `stay()` | Keeps the current step; patches applied; render follows | [CURRENT] |
| `GOTO` | `gotoStep(stepId)` | Exit hook, move, enter hook (spec §5.1, §5.6). A goto to the current step is a no-op | [CURRENT] |
| `CALL` | `call(scenarioId)` | Exit hook, push child frame (spec §4.2) | [CURRENT] |
| `CALL` | `call(scenarioId)`, then `.with(key, value)` / `.with(Map)` | Suspend the calling step (no exit hook), push the child, write the `with` entries into its `scenario` scope (spec §5.7.1) | [TARGET] |
| `COMPLETE` | `complete()`, `complete(Map data)` | Exit hook, pop; `data` is shallow-merged into the parent local context (spec §5.7). On the root: restart (spec §5.9) | [CURRENT] |
| `EXIT` | `exit()` | Exit hook, pop without merge; root behaviour per spec §5.9 | [CURRENT] |
| `COMPLETE`, `EXIT` | as above | Exit hook, pop; the caller *resumes* the calling step: `@OnReturn` or the defaults of spec §5.7.2. Writes into the child's `step`/`scenario` scope are a runtime error (spec §14.4) | [TARGET] |
| `FAIL` | `fail(message)`, `fail(message, cause)` | Writes global `error.message`; no navigation; no feedback | [CURRENT] |
| `FAIL` | same | Error toast with `message` (spec §5.10); no navigation; no context change | [TARGET] |

4.3. **[CURRENT]** Composition (instance methods, each returns a new result). **[REMOVED]** in 2.1: `withGlobal` and `withLocal` (§4.7, §14).

| Method | Effect |
|--------|--------|
| `withGlobal(Map)`, `withGlobal(key, value)` | Merges into the global patch; later keys win |
| `withLocal(Map)`, `withLocal(key, value)` | Merges into the local patch; later keys win |
| `withToast(Toast)` | Sets toast feedback |
| `withSticker(Sticker)` | Sets sticker feedback |

All four return a `FAIL` result unchanged. `hasPatch()` reports a non-empty patch.

4.4. **[REMOVED]** Convenience factories: `gotoStepWithGlobalPatch`, `gotoStepWithLocalPatch`, `stayWithLocalPatch`, `completeWithGlobalPatch`, static `withGlobalPatch(base, map)`, `withLocalPatch(base, map)`. Replacement: §4.7.

4.5. **[REMOVED]** Static `withPatch(base, global, local)` is `@Deprecated`.

4.7. **[TARGET]** Scoped writes (spec §14.4). Each method returns a new result; a `FAIL` result is returned unchanged.

| Method | Writes |
|--------|--------|
| `set(key, value)`, `set(ContextKey<T>, T)`, `set(Map)` | Nearest scope of the current frame that contains the key; otherwise the declared scope (§7.2); otherwise `scenario` |
| `setStep(key, value)`, `setStep(Map)` | `step` scope |
| `setScenario(key, value)`, `setScenario(Map)` | `scenario` scope |
| `setSession(key, value)`, `setSession(Map)` | `session` scope |
| `unset(key)` | Removes the key from the nearest scope that contains it |

Which step or frame receives the writes depends on the result kind (spec §14.4): a `gotoStep` writes `step` keys into the target step; `complete`/`exit` with `step` or `scenario` writes raise `ScenarioRuntimeException` (`Patch on a frame that is being removed at scenario <id> step <step>; use complete(data) or setSession`). Values MUST be of a supported type (spec §14.6) and match a declared `ContextKey` type. `null` values are rejected; use `unset`.

4.6. **[CURRENT]** Feedback types (`….model`):
- `Toast` factories: `info`, `success`, `warning`, `error`, each taking a message key or a `ResolvableText`. Default TTL 3 s.
- `Sticker` factories: `pool(key)`, `emoji(value)`, `file(path)`. Default TTL 8 s.
- When a toast has channel `BUBBLE` and a sticker is present, the toast channel is dropped (`FrameFeedback.of`).

## 5. Hook-effect matrix

5.1. **[CURRENT]**

| Handler | Patches | Navigation kinds | `FAIL` | Feedback |
|---------|---------|------------------|--------|----------|
| `@OnStepEnter` | Applied, before navigation | Applied; may leave before rendering | Writes `error.message`; arms the enter guard; a child frame exits to its caller | Not emitted |
| `@OnStepExit` | Applied unless `FAIL` | Ignored; the surrounding transition continues | Vetoes the transition; writes `error.message`; patches skipped | Not emitted |
| `@Action` via `invoke` | Applied (§7.3) | Applied | Writes `error.message`; stays | Emitted on success; result feedback overrides YAML feedback |
| `@Action` via `commit` | Applied (§7.3) | Applied; non-`STAY` suppresses `next` | Writes `error.message`; stays | Emitted on success, as for `invoke`. A nested frame's toast or sticker wins when present; otherwise the commit result's own feedback is shown |

5.2. **[TARGET]** Differences from §5.1:

| Handler | `FAIL` | Exception | Other |
|---------|--------|-----------|-------|
| `@OnStepEnter` | Error toast with `message`; guard armed; child exits to caller (spec §5.1) | Generic toast + log | Loader and `clear` no longer run before it (spec §5.1) |
| `@OnStepExit` | Veto + error toast (spec §5.6) | Generic toast + log; veto | Not dispatched before a call (spec §5.7.1) |
| `@OnReturn` | Error toast; the calling step renders | Generic toast + log; the step renders | Replaces re-entry: `@OnStepEnter` is not dispatched on return (spec §5.7.2) |
| `@Action` via `invoke` | Error toast; stays | Generic toast + log; stays | Unresolvable action → generic toast + log |
| `@Action` via `commit` | Error toast; stays (spec §13.5.3) | Generic toast + log; stays | Typed value parameter; value not written (§11); toast/sticker of a successful result applied as for `invoke` (fixes §15.4) |

In every row `error.message` MUST NOT be written.

5.3. **[CURRENT]** Do not navigate from `@OnStepExit`. Only `stay()`, patches, and `fail()` have an effect there. `fail()` from an exit hook is the only way to refuse leaving a step; the veto also covers `cancel`.

5.4. **[CURRENT]** The enter hook runs once per step visit. **[CURRENT]** A return from a child re-arms it, so it runs again; **[TARGET]** a return resumes the step without it (spec §5.1, §5.7.2). A non-`STAY` enter result arms the guard before navigating. Bounds (spec §5.8): 64 chained entries, 32 skipped inputs, 32 frames, each raising `ScenarioRuntimeException`.

## 6. `ControllerContext`

6.1. **[CURRENT]** `record ControllerContext(String scenarioId, String stepId, ActionInvocation action, ScenarioContext scenarioContext, ScenarioAdapterContext adapterContext)`.

| Member | Returns |
|--------|---------|
| `scenarioId()`, `stepId()` | Current frame |
| `action()` | The invocation for `@Action`; `null` for enter and exit hooks |
| `actionArgument()` | `action().argument()`, or `null` |
| `get(key)` | `scenarioContext().get(key)` (§7.1) |
| `getString(key)` | `get(key).toString()`, or `null` |
| `scenarioContext()` | Read-only view |
| `adapterContext()` | Host context |
| `stay()`, `gotoStep(id)`, `complete()`, `complete(Map)`, `exit()`, `fail(message)` | Same as the `ControllerResult` factories |
| `call(id)` | `CallBuilder`, not a `ControllerResult`. `with(key, value)` / `with(Map)` seed the child scenario scope; `toResult()` returns `ControllerResult.call`. A handler may return the `CallBuilder` itself; the dispatcher calls `toResult()` |

`fail(message, cause)` exists only as `ControllerResult.fail`.

6.2. **[TARGET]** Handlers and loaders do not see the loader overlay (spec §14.2). On this branch `get(ContextKey)`, `isFilled`, `step()` / `scenario()` / `session()`, and `call(id)` returning `CallBuilder` are already implemented (`call` is §6.1). `ScopeView` has `get`, `contains`, and `asMap`, and does not have `keys`. The table is the remaining target, not a second description of the code. Additions to `ControllerContext`:

| Member | Returns |
|--------|---------|
| `get(key)` | Value by `step → scenario → session` (spec §14.2) |
| `get(ContextKey<T>)` | Typed value; `null` when absent |
| `isFilled(key)` | The presence test of spec §13.3.1, same resolution |
| `step()`, `scenario()`, `session()` | Read-only `ScopeView` of one scope (`get`, `contains`, `keys`) |
| `call(id)` | `CallBuilder`: `.with(key, value)`, `.with(Map)`. The draft wording that the builder itself is a `ControllerResult` (§4.2) is not how this branch works: the code returns `CallBuilder`, and `toResult()` produces the result. Whether the builder should *be* a `ControllerResult` is left open with the rest of this target |

`ControllerContext` offers the factories of §4.2 and the writes of §4.7 through the results it returns: `ctx.stay().set("tasks.viewMode", "done")`.

## 7. Context, scopes, and persistence

The normative model is spec §14. Public English scope guidance is in [Controllers](../controllers.md) and the [Scenario DSL reference](../scenario-dsl.md).

7.1. **[TARGET]** Scopes and reads (spec §14, §14.2):

| Scope | Lifetime | Typical writer |
|-------|----------|----------------|
| `step` | From entering the step until it is left; survives a call and the return | `setStep`; engine: pagination `page`; `VisibilityPatch` |
| `scenario` | One frame | `set` / `setScenario`; engine: input `target`, in-mapping, `details.as`; caller defaults for `complete(data)` |
| `session` | The session; survives root restarts | `setSession`; `SessionInitializer` (§7.5) |
| overlay | One render | Loaders (§10.5) |

Handlers and loaders read `step → scenario → session`; render-time readers put the overlay first. One rule serves value reads and presence tests (resolved Q5). A child frame does not see its caller's `step` and `scenario` scopes. `session` MUST NOT carry the current object of a scenario; pass it with `call(id).with(…)`, YAML `in`, or `details.as`.

7.2. **[TARGET]** `ContextKey<T>` declarations (spec §14.5):

```java
public final class TaskKeys {
    public static final ContextKey<String>  TASK_ID   = ContextKey.scenario("task.id", String.class);
    public static final ContextKey<String>  VIEW_MODE = ContextKey.step("tasks.viewMode", String.class);
    public static final ContextKey<Integer> PAGE      = ContextKey.step("tasks.page", Integer.class);
}
```

- Factories: `ContextKey.step`, `ContextKey.scenario`, `ContextKey.session`, each `(String name, Class<T> type)`.
- Discovery: at startup the engine scans the application's base packages (the same packages as the Spring component scan that finds scenario controllers) and collects every `static final ContextKey` field of every class there, like component scanning. No annotation is needed; the declaring class (e.g. `TaskKeys`) need not be a bean. Two declarations of one name with a different scope or type fail startup: `Context key <name> declared with conflicting scope or type: <a>, <b>`.
- Declaration is optional in 2.1 and mandatory by 1.0.

7.3. **[TARGET]** Writes: §4.7 and spec §14.4. Patches are applied after the result kind is resolved:
- `stay`: current step and frame;
- `gotoStep(x)` / `next`: the left step's scope is cleared, then `step` writes go to `x`;
- `call`: the calling step and frame, before the child is pushed;
- `complete` / `exit`: only `session` writes are allowed;
- `FAIL`: nothing is written;
- exit hook: applied only when the hook does not veto.

7.4. **[TARGET]** Typed persistence (spec §14.6):
- `ContextCodec` encodes each value as `{ "t": "<type>", "v": <value> }`. Types: `string`, `boolean`, `int`, `long`, `double`, `decimal`, `date`, `time`, `datetime`, `instant`, `enum:<class>`, `list`, `map`.
- `ScenarioStore` receives and returns a `StoredSession { formatVersion, session, frames[] }`; a frame holds `scenarioId`, `stepId`, `callStepId`, `stepEntered`, `headerInherit`, `step`, `scenario`. A store saves it as JSON text and does not handle types.
- Snapshots of `formatVersion: 1` (the baseline) are read as: `local` → `scenario`, `global` → `session`, empty `step`, untyped values.

7.5. **[TARGET]** `SessionInitializer` SPI: `Map<String, Object> initialize(ScenarioAdapterContext)` fills the `session` scope when a session is created. Optional; at most one bean.

7.6. **[TARGET]** Reserved keys: spec §14.3. `error.message` is not reserved and is not written by the engine.

7.7. **[CURRENT]** Baseline model (`ContextHelper`, `ScenarioTransitionAlgorithm`):
- Two scopes. *Global*: session-wide, survives pushes, pops, and root restarts; written by `withGlobal`, the engine (pagination `page`, `.current`, `.total`, the `details` selection, `error.message`). *Local*: one frame, kept across `goto`; written by `withLocal`, input `target`, `complete(data)` into the parent; a child starts empty unless seeded by `details`, a `CALL` local patch, or header inheritance (copy of the parent local context).
- Value reads take local when it *contains* the key, else global. Presence tests (`ContextHelper.isFilled`) take local if filled, else global.
- `FAIL` writes no patch. `CALL`: the global patch is applied, the local patch seeds the child. Other kinds: global then local patch on the current frame before the transition, so local patches on `complete`/`exit` are lost.
- Patches cannot remove keys; `""` is written instead. Values are persisted as given; `FileScenarioStore` uses a plain `ObjectMapper`, so types are not preserved.

## 8. `VisibilityPatch`

8.1. **[CURRENT]** `VisibilityPatch.visible(String elementId, boolean visible)` returns `Map.of("__ui.visible.<elementId>", visible)`. A blank `elementId` raises `IllegalArgumentException`.

8.2. **[CURRENT]** The map MUST be applied as a local patch: `result.withLocal(VisibilityPatch.visible("advanced", show))`. The override follows the frame. **[TARGET]** It is a `step` scope write: `result.setStep(VisibilityPatch.visible("advanced", show))`. With `gotoStep(x)` it lands in step `x` (spec §14.4).

8.3. **[CURRENT]** The override applies to a row or button with a matching `id` (spec §7.2.2). A non-`Boolean` value under `__ui.visible.*` raises `IllegalStateException` at render (spec §16).

8.4. **[CURRENT]** Value-based visibility belongs in Java. `visibleWhen` `filled` and `empty` are presence tests on `{ key, <operator>: <boolean> }`: `filled: true` and `empty: false` show a filled key, `filled: false` and `empty: true` show an empty key, and a null flag means `true` with a load-time warning. `eq`, `neq`, `isTrue`, and `isFalse` are rejected at load with `<path> has unknown key: <operator>` (spec §17). Use `VisibilityPatch` or a presence flag from `@ScenarioLoad` (blank or omitted overlay key means empty; `Boolean.FALSE` counts as filled). Visibility groups are not part of the DSL. **[TARGET]** Operand form `{ filled: <key> }` / `{ empty: <key> }` without a separate `key` field (spec §7.2.1).

8.5. **[TARGET]** A row or button that declares both `visible` and `visibleWhen` is a load error (resolved Q6, spec §7.2.2, §15). **[CURRENT]** Both are accepted, and `visibleWhen` silently wins over `visible`; a `VisibilityPatch` override wins over both.

## 9. Choice providers

9.1. **[CURRENT]** A provider is a Spring bean that implements `….choice.ChoiceProvider` and carries `@ChoiceSource("<id>")`. YAML references it with `input.source: <id>` (spec §13.8.1).

```java
@Component
@ChoiceSource("projects")
public class ProjectChoices implements ChoiceProvider {
    @Override
    public List<ChoiceOption> getOptions(ChoiceProviderContext context) {
        return projectService.list().stream()
                .map(p -> new ChoiceOption(p.id().toString(), null, p.name()))
                .toList();
    }
}
```

9.2. **[CURRENT]** `ChoiceProvider`:

| Method | Contract |
|--------|----------|
| `List<ChoiceOption> getOptions(ChoiceProviderContext)` | Returns the options, or one page of them (§9.4). Option values MUST be non-null and unique |
| `default long count(ChoiceProviderContext)` | Total number of options; default `getOptions(context).size()` (0 for `null`) |

A provider MUST NOT navigate and MUST NOT modify scenario state.

9.3. **[CURRENT]** `record ChoiceOption(String value, String textKey, String text)`; the constructor `ChoiceOption(value, textKey)` sets `text` to `null`. `value` is what the input stores (or, with `commit`, passes to the handler — §11).

9.4. **[CURRENT]** `ChoiceProviderContext`: `scenarioId()`, `stepId()`, `locale()`, `scenarioContext()`, `page()` (default 0, zero-based), `pageSize()` (default 0 = all options). With `pagination` declared (spec §13.9):
- a provider MAY return the full list; the engine slices it;
- a provider that returns one page MUST override `count`, or pagination collapses to one page.

**[TARGET]** During the render, `scenarioContext()` includes the loader overlay. (resolved Q19, spec §14.2).

9.5. **[CURRENT]** Runtime errors (`DefaultChoiceOptionsResolver`, `ScenarioRuntimeException`): unregistered source; null or repeated option value (spec §13.8). An empty list renders `emptyState`.

9.6. **[CURRENT]** `source.enum` and `source.options` need no provider; the engine builds the options (`EnumChoiceSources`, spec §13.8.2–13.8.3). Enum class and constants are validated at bootstrap and at hot deploy (§13).

9.7. **[REMOVED]** The `Countable` SPI (`….choice.Countable`, `CountContext`, the bundled `ListOrEnumCountable`) and YAML `count: true` on `scenario`/`invoke` actions are not part of 2.1 (spec §12.3, §17). Counters come from a loader (§10.8). On the baseline, `Countable` beans still append ` (n)` to labels of actions with `count: true`; the corpus does not use it.

## 10. Loaders

10.1. **[CURRENT]** Declaration and signature:
- A loader is a method of any Spring bean, annotated `@ScenarioLoad("<name>")`.
- It MUST take exactly one parameter of type `LoaderContext` and return a type assignable to `Map`.
- Names are global across the application, not scoped by scenario.
- Only methods declared on the bean's user class are scanned (`getDeclaredMethods`); inherited and interface `default` methods are NOT discovered, unlike handlers (§3.2).

```java
@ScenarioLoad("wishesList")
Map<String, Object> wishes(LoaderContext ctx) {
    return Map.of("wishes.count", wishService.count(ctx.global().get("user.id")));   // [CURRENT] API
}
```

10.2. **[CURRENT]** `record LoaderContext(String scenarioId, String stepId, ScenarioContext context, ScenarioAdapterContext adapter)`. `context` reads `step → scenario → session` (spec §14.2) from defensive copies and is read-only.

10.3. **[CURRENT]** Result handling (`ScenarioLoadRegistry.invoke`):
- `null` → empty map; null keys are dropped; keys are converted with `toString()`.
- A non-`Map` return value raises `IllegalStateException`: `Loader <name> must return Map`.
- A `RuntimeException` from the loader propagates as is; a checked exception is wrapped in `IllegalStateException`.

10.4. **[REMOVED]** Enter-time load and `load: { name, scope }` (issue #9).

10.5. **[CURRENT]** Render-time provider (spec §4.3):
1. The loader runs during every render of the declaring step (spec §5.2), not on enter. Step enter does not invoke it.
2. It is invoked at most once per dispatch; repeated renders in that dispatch reuse the result.
3. The result is an overlay: not written to any context, not persisted, discarded after the dispatch.
4. Overlay entries whose key equals `input.target`, equals `<target>.entities`, or starts with `__ui.` are dropped and reported to diagnostics.
5. Render-time readers resolve overlay → `step` → `scenario` → `session`; handlers and loaders resolve `step` → `scenario` → `session` (spec §14.2).
   Inherited header rows read the ancestor frame that declares them: its overlay, `step`, and `scenario` scopes, then `session`. To build it, the ancestor's calling-step loader also runs while a child frame renders, at most once per dispatch (resolved Q23, spec §4.3.3, §6.3). Loaders MUST NOT assume they run only for the current frame.
6. On an exception: the frame renders without overlay, the generic error toast is emitted, the exception is logged with its cause, and no transition or context change occurs.

10.6. **[TARGET]** Loader obligations:
- A loader MUST be side-effect free: it MUST NOT change domain or session state, and its result MUST NOT depend on how often it is invoked.
- It MAY read the context and query services.
- `LoaderContext.context` is read-only.
- One-time initialisation (defaults, resolved ids, initial page) belongs to `@OnStepEnter`.
- Parameters that select what a loader shows are `step` scope keys written by handlers: `invoke` → `stay().set("tasks.viewMode", …)`. The pagination page key is in `step` too; reset it with `set(page, 0)`. The next render recomputes the overlay.

10.7. **[TARGET]** Only `load: <name>` is accepted. `ScenarioLoadSpec.LoadScope` and the `{name, scope}` form are removed (§14).

10.8. **[TARGET]** Counters on buttons and fields (spec §12.3). The only way is a loader that returns the number, which the document shows through `textKey` + `args: [ { ref: <key> } ]` or `field.source`:

```java
@ScenarioLoad("tasksList")
Map<String, Object> tasksList(LoaderContext ctx) {
    TaskCounts c = tasks.counts(ctx.context().get("user.id"));
    return Map.of("tasks.active.count", c.active(), "tasks.completed.count", c.completed());
}
```

## 11. Commit handlers

11.1. **[CURRENT]** `input.commit: <action>` resolves an `@Action` like `invoke` (§3.6). Bootstrap and hot deploy fail when it is not resolvable: `Commit action not found: name=<name> scenario=<id> step=<step>` (`ScenarioCommitValidator`). Signature checks run as in §11.3.

11.2. **[CURRENT]** Typed value parameter (spec §13.5.2). A commit handler MUST declare exactly one value parameter, i.e. a parameter whose type is not one of the types in §3.4. It MAY also declare the §3.4 types.

| `input.type` | Value parameter type |
|--------------|----------------------|
| `text` | `String` (trimmed) |
| `number` | `Long` |
| `date` | `LocalDate` |
| `time` | `LocalTime` |
| `date_time` / `datetime` | `LocalDateTime` |
| `choice` | `String` (the selected `ChoiceOption.value`). With `source.enum`, the enum type is also accepted; the engine converts the value by constant name (resolved Q21) |
| `boolean` | `Boolean` |

```java
@Action("apply-title") ControllerResult onTitle(String value, ControllerContext ctx)
@Action("apply-due")   ControllerResult onDue(LocalDate value)
@Action("apply-level") ControllerResult onLevel(Level value)            // choice over source.enum: com.example.Level
```

A commit handler receives only the value. Text entities are neither passed nor written to `<target>.entities`; passing them is a possible future extension (resolved Q22).

**[CURRENT]** The `text`, `number`, `date`, `time`, and `date_time` parsers already produce `String`, `Long`, `LocalDate`, `LocalTime`, and `LocalDateTime`.

11.3. **[CURRENT]** Bootstrap and hot deploy MUST fail when:
- a commit handler has no value parameter, more than one, or a type that does not match the table (for `source.enum`: `String` or exactly that enum class);
- an action with a value parameter is referenced by `invoke`;
- `commit` is declared on `type: none` (load error) or together with `details` (load error).

11.4. **[CURRENT]** Runtime (spec §13.5.3–13.5.4):
1. The value is NOT written to `target` or `<target>.entities`.
2. The handler receives it as the value parameter. `ControllerContext.action().argument()` is `null`.
3. `STAY`: patches applied, then `next` if declared; otherwise the step stays and prompts again.
4. Other non-`FAIL` kinds: applied as for `invoke`; `next` is not followed.
5. `FAIL`: error toast; the user stays.
6. `target` is REQUIRED and is never written by the engine; the handler MAY write it via a patch (for example to drive the prefill).
7. Single-option auto-selection does not apply.

## 12. Error handling

12.1. **[CURRENT]**

| Source | Effect |
|--------|--------|
| `fail(message)` from any handler | Global `error.message` = `message`; no toast |
| Handler exception | `fail("Handler <class>#<method> failed: …", cause)`; cause not logged |
| Handler `Error` | Rethrown |
| Inaccessible handler | `ScenarioRuntimeException` |
| Unknown action | `fail("unknown action: <name>")` |
| Loader exception | `error.message` = exception message or `Load failed` |
| Input parse / validation failure | `error.message` = resolved `scenario.input.parse-error` / validation key; reset on accepted text |

12.2. **[TARGET]** (spec §5.10)

| Source | Toast | Diagnostics |
|--------|-------|-------------|
| `fail(message)` from enter, exit, action, or commit handler | Error toast with `message` as literal text | MAY be logged |
| Handler exception | Generic error toast; exception text never shown | MUST be logged with cause |
| Loader exception | Generic error toast | MUST be logged with cause |
| Unresolvable `invoke` / `commit` action | Generic error toast | MUST be logged |
| Parse / validation failure | Error toast with the resolved key | — |

Rules:
- After a user-facing error the user stays on the step, except an enter-hook `FAIL` in a child frame (§5).
- The engine MUST NOT write `error.message`.
- Developer errors (`ScenarioParseException`, spec §16 runtime errors, `Error`, inaccessible handler) are not toasts; they propagate to the host.
- The generic toast text is the message key `scenario.error.generic`, resolved through the host `ScenarioMessageResolver` like `scenario.input.parse-error`. The fallback is `Something went wrong. Please try again.`. Hosts localise it in their message source, for example `scenario.error.generic=Что-то пошло не так. Попробуйте ещё раз.` (resolved Q20, spec §5.10).

12.3. **[TARGET]** Feedback rules for the Java API (resolved):
- `fail(message)` shows `message` literally as the error toast text; it is not resolved as a message key. Localisation keys for `fail` are a possible future extension. This differs from `Toast.error(String)`, which takes a key.
- `withToast`/`withSticker` on a `FAIL` result are ignored. A failed dispatch shows exactly one toast, the error toast, on the default channel.
- The toast and sticker of a successful commit result are applied as for `invoke` (spec §13.5.3).

## 13. Bootstrap and hot deploy

13.1. **[CURRENT]** `ScenarioBootstrap` runs on `ContextRefreshedEvent` (lowest precedence), in this order:
1. Fragments are loaded.
2. `@ScenarioController` beans are collected; generic controllers are set aside; descriptors are loaded; the checks of §2 run.
3. `ScenarioModelValidator` runs; definitions and controllers are registered.
4. `ScenarioDefinitionContributor` beans run (§1.5).
5. Handler index (§3.2) → choice providers (§9.1) → `ChoiceSourceValidator` → loader index (§10.1) → `ScenarioLoadValidator` → `ScenarioCommitValidator` → `ScenarioCallTargetValidator`.
6. Root check, when `scenario.engine.require-root` is `true` (default).
7. All registries are frozen; later `register*` calls raise `IllegalStateException` (`… is frozen`).

13.2. **[CURRENT]** Validators and their errors:

| Validator | Checks | Error |
|-----------|--------|-------|
| `ChoiceSourceValidator` | Provider id registered; enum class, enum type, and constants; static options non-empty, values non-blank and unique | `Choice provider not found: source=<id> …`; spec §13.8.2 messages |
| `ScenarioLoadValidator` | `load` name registered | `Load not found: name=<n> scenario=<s> step=<st>` |
| `ScenarioCommitValidator` | `commit` resolvable via §3.6; exactly one value parameter of the type in §11.2; no `invoke` of value-parameter handlers | `Commit action not found: …`; `Commit handler … must declare exactly one value parameter …`; `Invoke action … references value-parameter handler …` |
| `ScenarioCallTargetValidator` | `call.id` registered | load error |

`ChoiceSourceValidator` invokes `EnumChoiceSources.validate`, so enum errors fail bootstrap and hot deploy rather than the render. This resolves spec Appendix A, Q10.

13.3. **[CURRENT]** `ScenarioHotDeployer.deploy` runs `ScenarioModelValidator`, `ScenarioCallTargetValidator`, `ChoiceSourceValidator`, `ScenarioLoadValidator`, and `ScenarioCommitValidator` (including commit handler signatures and `invoke` checks) before publication. A failure leaves the previous definition serving.

13.5. **[CURRENT]** `deploy(definition, controller)` publishes the definition first, then replaces the controller and re-indexes its handlers. Re-indexing replaces the scenario's handler maps.

## 14. Removed in 2.1

| Item | Status | Replacement |
|------|--------|-------------|
| YAML `set` action, including `reload: true` (`ScenarioTransitionAlgorithm.applySet`) | [REMOVED] | `invoke` → handler returning `stay()` with a patch; the next render re-runs the loader |
| Any "reload" of a loader | [REMOVED] | None. Render-time loaders (§10.5) recompute on every dispatch |
| Step `clear` (`applyStepClear`, writes `""` before load) | [REMOVED] | `@OnStepEnter` returning `stay().unset(key)` or `set(key, "")` |
| `load: { name, scope }` and `ScenarioLoadSpec.LoadScope` | [REMOVED] | `load: <name>`; overlay instead of a scope |
| Loader writing to the context | [REMOVED] | Overlay (§10.5); state changes belong to handlers |
| Step `nextBy` | [REMOVED] | Commit handler returning `gotoStep` (§11) |
| `visibleWhen` `eq`/`neq`/`isTrue`/`isFalse`/`key` | [REMOVED] | `VisibilityPatch` or a presence key (§8.4) |
| `error.message` written by the engine | [REMOVED] | Toasts (§12.2) |
| `ControllerResult.withPatch(base, global, local)` | [REMOVED] (deprecated) | `set` / `setStep` / `setScenario` / `setSession` (§4.7) |
| `withGlobal`, `withLocal`, and the `…WithGlobalPatch` / `…WithLocalPatch` factories | [REMOVED], no aliases | §4.7; `call(id).with(…)` for seeding a child |
| `LoaderContext.global()` / `local()` | [REMOVED] | `LoaderContext.context()` (§10.2) |
| YAML `details.globalTarget` | [REMOVED] | `details.as` (spec §13.10) |
| Re-entering the calling step after a child returns | [REMOVED] | Resume + `@OnReturn` (§3.4a, spec §5.7.2) |
| `@OnStepExit` before a call | [REMOVED] | None; a call suspends the step |
| `count: true` on `scenario`/`invoke`; `Countable`, `CountContext`, `ListOrEnumCountable` | [REMOVED] | Loader returns the number; button `textKey` + `args` `ref` (§10.8) |
| `button.command` | [CURRENT] rejected at load | `button.action` |

The YAML rejections are defined by spec §17.

## 15. Implementation observations

Facts found in the code that are not covered by the spec. They do not change the contract above.

15.1. **[CURRENT]** `ChoiceProviderIndexBuilder` reads the annotation with `bean.getClass().getAnnotation(ChoiceSource.class)`. `@ChoiceSource` is not `@Inherited`, so for a CGLIB-proxied provider the lookup returns `null` and bootstrap fails with `NullPointerException`. Candidate fix: `AnnotationUtils.findAnnotation(ClassUtils.getUserClass(bean), …)`.

15.2. **[CURRENT]** Loader discovery does not scan superclasses or interfaces (§10.1), unlike handler discovery (§3.2).

15.3. **[CURRENT]** `ControllerResult.failCause()` is never read by the engine; handler exceptions are not logged (§3.8).

15.4. **[CURRENT]** The enter hook's own toast and sticker are not emitted, including when the result is not `STAY` (§5.1). Feedback produced by the navigation that result performs (`@OnReturn`, a further call) is kept. A successful commit result's toast and sticker are applied as for `invoke` (§5.1, spec §13.5.3).

15.5. **[CURRENT]** `LoaderContext` maps are mutable copies (§10.2), while spec §4.3 states read-only copies.

15.6. **[CURRENT]** `withLocal(key, null)` and `withGlobal(key, null)` throw `NullPointerException` (`Map.of`).

## Appendix A. Discrepancies in `docs/controllers.md`

> **Historical.** This table was captured when `controller-api-2.1.md` was written
> against an older `docs/controllers.md`. Many rows are stale because the public
> controller guide has since been updated; use `docs/controllers.md` as the
> source of truth for hosts.

Compared with the code at 7c6906c. `docs/controllers.md` is not modified by this document.

| # | `docs/controllers.md` | Code | Kind |
|---|----------------------|------|------|
| A1 | Links YAML syntax to `scenario-dsl.md` | 2.2 draft is `scenario-dsl-2.2.md` | Stale link |
| A2 | No `@ScenarioLoad`, `LoaderContext`, or loader rules | `@ScenarioLoad`, `LoaderContext`, `ScenarioLoadRegistry`, `ScenarioLoadValidator` exist (§10) | Omission |
| A3 | No `input.commit` | `ScenarioCommitValidator`; `advanceAfterInput` dispatches `ActionInvocation(commit, null)` (§11.1) | Omission |
| A4 | Hook matrix: `@Action` feedback "emitted on successful result frame" | True for `invoke` and for `commit` (§5.1) | Aligned |
| A5 | Missing-action behaviour not stated | `fail("unknown action: <name>")` → `error.message` (§3.7) | Omission |
| A6 | Exception cause "available for logging" | Cause is carried but never logged or read by the engine (§15.3) | Misleading |
| A7 | No `@ChoiceSource` bootstrap errors; no `@ChoiceSource` contract | Must implement `ChoiceProvider`; blank and duplicate ids fail (§2) | Omission |
| A8 | "The bundled `Countable` handles a child scenario whose start step is a choice" | Only when the choice has a provider `source`; `enum` and `options` are not counted | Superseded by 2.1 (`Countable` removed, §9.7) |
| A9 | No `ScenarioDefinitionContributor`, `ScenarioHotDeployer`, or hot-deploy validation scope | Exist; load and commit validators skipped on hot deploy (§1.5, §13.3) | Omission |
| A10 | `VisibilityPatch` blank id not mentioned | `IllegalArgumentException` (§8.1) | Omission |
| A11 | `ScenarioContext` "local-before-global" | Local wins when it *contains* the key, even if blank (§7.1) | Imprecise |
| A12 | Patch semantics omit removal | Patches cannot remove keys or hold `null` (§7.3, §15.6) | Omission |
| A13 | "Handlers are indexed across the whole class hierarchy" (handlers only) | Loaders are not (§15.2) | Omission |
| A14 | Lookup table lists three annotations | Also `@ScenarioLoad`, `@ChoiceSource`, `@ScenarioDescriptor` attributes (`value`/`path`) | Omission |
| A15 | No mention of the `@ChoiceSource` proxy limitation | §15.1 | Omission |
| A16 | `fail` → `error.message`; hook matrix uses `error.message` | Correct for the baseline; 2.1 replaces it with toasts (§12.2) | Superseded by 2.1 |

Verified as accurate: controller declaration and descriptor rules; parameter table and signature errors; void/null → `STAY`; handler hierarchy indexing; result kinds and patch application (`CALL` local patch seeds the child); exit-hook veto and its coverage of `cancel`; enter guard and bounds; generic fallback and legacy `prefix:suffix` lookup; `actionArgument()`; `VisibilityPatch` usage; `ChoiceOption(value, null, text)`; provider pagination and `count`; `Countable` error wrapping (removed in 2.1).

## Appendix B. Spec cross-reference

| This document | Spec (`scenario-dsl-2.2.md`) |
|---------------|------------------------------|
| §1 Controllers | §3 Scenario document; §15 Bootstrap validation |
| §3 Handlers | §5.1 Enter; §5.6 Leave; §12.2 `invoke` resolution |
| §4 `ControllerResult` | §5.7 Call and return; §5.9 Root; §12.4 Feedback |
| §5 Hook-effect matrix | §5.1, §5.6, §5.8, §5.10 |
| §3.4a `@OnReturn`, §4.7 writes | §5.7 Call and return; §14.4 Writes |
| §7 Context | §14 Context and state |
| §8 `VisibilityPatch` | §7.2 Visibility |
| §9 Choice providers | §13.8 Choice sources; §13.9 Pagination |
| §10.8 Counters | §12.3 Counters; §17 |
| §10 Loaders | §4.3 `load`; §5.2 Render; §14.2 |
| §11 Commit handlers | §5.3, §5.5; §13.5 Buffered input |
| §12 Errors | §5.10 User-facing errors; §16 Runtime errors |
| §13 Bootstrap, hot deploy | §15; Appendix A Q9, Q10 |
| §14 Removed | §17 Rejected constructs; §18.2 History |
