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

# Controllers

Controllers connect Scenario YAML to application logic. YAML remains the
source of the static graph and screen structure; controllers load data,
apply context patches, perform side effects, and choose dynamic transitions.

YAML syntax is defined only by the
[Scenario DSL reference](scenario-dsl.md).

## Declare a controller

```java
@ScenarioController(id = "profile")
@ScenarioDescriptor("classpath:/scenarios/scenario-profile.yaml")
public class ProfileScenarioController {
}
```

The controller must be a Spring bean. `@ScenarioController` is itself a
component stereotype. A non-generic controller requires
`@ScenarioDescriptor`, and its id must equal the YAML root `id`.

The scenario id is not the bean name. The bean is named
`profileScenarioController`, the name Spring derives from the class; add an
explicit `@Component("...")` to the controller if a particular bean name
matters. Earlier 0.1.x releases accepted `@ScenarioController("profile")` and
used that string for both, which relied on a convention Spring Framework 6.2
deprecates and 7.0 drops.

## Handlers

```java
@OnStepEnter("edit")
ControllerResult prepare(ControllerContext context) {
    return context.stay()
            .setScenario("profile.name", profileService.currentName());
}

@OnStepExit("edit")
ControllerResult normalize(ScenarioContext context) {
    String name = context.getString("profile.name");
    return ControllerResult.stay()
            .setScenario("profile.name", name == null ? "" : name.trim());
}

@Action("save")
ControllerResult save(ControllerContext context) {
    profileService.save(context.getString("profile.name"));
    return context.gotoStep("saved");
}
```

Supported annotations:

| Annotation | Lookup key | Purpose |
|------------|------------|---------|
| `@OnStepEnter("step")` | Scenario id + step id | Prepare a step before rendering |
| `@OnStepExit("step")` | Scenario id + step id | Normalize state before leaving |
| `@Action("name")` | Scenario id + action name | Handle YAML `type: invoke` or `input.commit` |

An `@Action` referenced from `input.commit` must declare exactly one additional
value parameter (`String`, `Long`, `LocalDate`, `LocalTime`, `LocalDateTime`,
`Boolean`, or an enum when the choice uses `source.enum`). The engine passes
the accepted input value and does not write `target` or `<target>.entities`.
Such handlers must not be referenced from `type: invoke`; bootstrap and hot
deploy reject that combination.

A handler may declare each of these parameter types at most once, in any
order:

| Type | Value |
|------|-------|
| `ControllerContext` | Scenario id, step id, action, state, adapter context, result factories |
| `ScenarioContext` | Read-only view. `get` / `isFilled` read `step`, then `scenario`, then `session`. A blank or present `null` in a nearer scope hides a farther value. `step()` / `scenario()` / `session()` are read-only `ScopeView`s |
| `ActionInvocation` | Invoke name and argument; allowed only on `@Action` |
| `ScenarioAdapterContext` | Host render and runtime context |

Return `ControllerResult`, `CallBuilder`, or `void`. A `void` or `null` result
means `STAY`. `ControllerContext.call` returns a `CallBuilder`, not a
`ControllerResult`. When the handler is declared to return `ControllerResult`,
finish the call with `toResult()`:

```java
return context.call("checkout").toResult();
```

A handler may instead be declared to return `CallBuilder`; the dispatcher
calls `toResult()` itself. `with(key, value)` or `with(map)` seeds the child
scenario scope. This return type is intentional: `call` builds a seeded call,
and only `toResult()` (or the dispatcher) turns it into a `ControllerResult`.
Unsupported parameters, duplicate parameter types, and other return types
fail bootstrap. `ActionInvocation` on an `@OnStepEnter` or `@OnStepExit`
method also fails bootstrap: enter and exit carry no invocation, so drop the
parameter or move the method to `@Action`.

An `@OnStepEnter` or `@OnStepExit` whose step id is not one of that scenario's
steps fails bootstrap and hot deploy with `ScenarioParseException`. A generic
controller is not checked. `@OnReturn` is a different annotation and is not
part of this check.

Handlers are indexed across the whole class hierarchy. A method inherited
from a superclass or a `default` method of an implemented interface is
registered as if it were declared on the controller, an override is invoked
instead of the inherited method, and a Spring-proxied controller is indexed
by its user class.

`ScenarioContext` is read-only. Return scoped writes on `ControllerResult`
(`setScenario`, `setSession`, `setStep`, `set`) instead of mutating maps.

## Result kinds

| Kind/factory | Applied effect |
|--------------|----------------|
| `stay()` | Keep the current step |
| `gotoStep(step)` | Exit current step, move, enter target |
| `context.call(scenario)` | Returns `CallBuilder`. `toResult()` exits the current step and pushes the child. `with(...)` seeds the child scenario scope |
| `complete(data)` | Complete child and shallow-merge data into parent local state |
| `exit()` | Pop child; root behavior follows adapter runtime policy |
| `fail(message)` | Write the message to global `error.message` and keep the user where they are |
| `ControllerResult.fail(message, cause)` | Same UI text; the throwable is delivered to `ScenarioDiagnostics`, not stored |

Writes compose fluently:

```java
return ControllerResult.gotoStep("summary")
        .setScenario("profile.name", normalizedName)
        .setSession("audit.actor", actorId);
```

### Legacy patch API (`withLocal` / `withGlobal`)

`ControllerResult.withLocal` / `withGlobal` (and the `*With*Patch` helpers) are
**deprecated** (`@Deprecated(forRemoval = false)`).
They remain supported for existing hosts; behaviour is unchanged.
Prefer `setScenario`, `setSession`, and `setStep`. Removal is tracked separately.

Scoped writes on `FAIL` are ignored. For `CALL`, seed the child with
`CallBuilder.with(...)` / `toResult()`. Legacy local patches on `CALL` still
work but log a warning.

For other successful kinds, scoped writes apply through the transition
algorithm; legacy patches still merge into the result as before.

An exception thrown by a handler becomes a `FAIL`. The user-visible
`error.message` is the resolved text of `scenario.handler.failed`
(`ScenarioEngine.HANDLER_FAILED_MESSAGE_KEY`), not the exception text. The
detail (`Handler Type#method failed: …`) and the throwable stay on
`ControllerResult.failCause()` and are delivered to `ScenarioDiagnostics`.
An unknown invoke writes `scenario.action.unknown` to the UI and reports
`UNKNOWN_ACTION` to diagnostics. Two cases are deliberately not failures: an
`Error` is rethrown untouched, because `OutOfMemoryError` is not a scenario
outcome, and a handler method the engine cannot invoke raises
`ScenarioRuntimeException`, because that is a wiring defect rather than a
business result.

## Hook effect matrix

Navigation order is exit hook, transition, then enter hook.

| Handler | Patches | Navigation result | `FAIL` | Feedback |
|---------|---------|-------------------|--------|----------|
| `@OnStepEnter` | Applied | Applied; may leave before rendering | Sets `error.message`; marks this visit entered; a failing child returns to its parent | Not emitted |
| `@OnStepExit` | Applied unless `FAIL` | Ignored; the surrounding transition continues | Vetoes the transition: the user stays on the step and `error.message` is set | Not emitted |
| `@Action` | Applied | Applied | Sets `error.message` and stays | Emitted on successful result frame |

`fail()` from an exit hook is the one way to refuse to leave a step. The veto
covers every path that runs the hook — `goto`, a scenario `call`, `complete`,
`exit`, and `cancel` — so a step that rejects its own state cannot be escaped
by pressing a cancel button. Exit patches are skipped in that case, because
the frame is not leaving.

Do not route from `@OnStepExit`: `gotoStep`, `call`, `complete`, and `exit`
returned there have no navigation effect. Use YAML, an action, or an enter
hook. Only `stay()`, patches, and `fail()` mean anything in an exit hook.

An enter hook runs once per step visit. Moving to a different step resets
the destination visit guard. `goto` to the same step does not re-enter. A
non-`STAY` enter result arms the guard before navigating, so an enter hook
that returns `gotoStep` to its own step does not run again on every dispatch.

Navigation is depth-bounded rather than recursive without a limit. A chain of
enter hooks that keep navigating (64 transitions), a chain of input steps
skipped because their targets are already filled (32 steps), or a runaway
`call` (32 frames) raises `ScenarioRuntimeException` naming the scenario and
step instead of ending in `StackOverflowError`.

## Returning from a child

`@OnReturn` runs on the calling step when a child scenario completes or exits.
Both `step` and `from` are optional; an empty value matches anything. The
method receives `ReturnContext`: `from()`, `outcome()` (`COMPLETED` or
`EXITED`), `data()`, and the same reads and factories as `ControllerContext`,
including `call`, which again returns `CallBuilder`.

If no `@OnReturn` handler matches, the engine uses a default. A step that
declares YAML `call` follows `next` when the child completes, completes the
parent when `next` is absent, and exits the parent when the child exits.
Any other step stays where it is, and complete data is written there. This
resume does not run `@OnStepEnter` again.

A non-generic controller may declare which keys `complete(data)` may return:

```java
@ScenarioController(id = "task-details", returns = {"task.points"})
```

An empty `returns` array leaves the contract open (any keys are allowed). On
`@ScenarioController(generic = true)`, `returns` is ignored. If a declared
controller returns a key that is not listed, the engine raises
`ScenarioRuntimeException` with
`Scenario <id> returned undeclared key <key>; declared: [<keys>]` before
`@OnReturn` runs and before data is written to the caller. The same check
applies to root `complete(data)` and to a propagated `complete(data)` from
`@OnReturn`. Blank entries in `returns` fail startup and hot deploy.

## Action scope and generic controllers

Action names are scoped by scenario:

```java
@ScenarioController(id = "profile")
@ScenarioDescriptor("classpath:/scenarios/scenario-profile.yaml")
class ProfileController {

    @Action("save")
    ControllerResult saveProfile() {
        return ControllerResult.stay();
    }
}

@ScenarioController(id = "settings")
@ScenarioDescriptor("classpath:/scenarios/scenario-settings.yaml")
class SettingsController {

    @Action("save")
    ControllerResult saveSettings() {
        return ControllerResult.stay();
    }
}
```

Both `save` handlers are valid. Runtime lookup first checks the current
scenario and then the generic controller.

One generic controller may provide fallback handlers for dynamically
registered scenarios:

```java
@ScenarioController(generic = true)
public class GenericScenarioController {

    @Action("close")
    ControllerResult close() {
        return ControllerResult.exit();
    }
}
```

A generic controller does not require a descriptor. At most one is allowed.
Scenario-specific enter, exit, and action handlers take precedence over
generic handlers with the same key.

Exact invoke names are preferred. The engine retains legacy lookup where
`name: operation:value` may fall back to `@Action("operation")`. New YAML
must keep payload separate:

```yaml
action:
  type: invoke
  name: operation
  argument: value
```

Read it with `context.actionArgument()` or
`context.action().argument()`.

## Visibility

Rows and buttons with an `id` and `visible` default can be changed through
the public `VisibilityPatch` helper:

```yaml
- row:
    id: advanced-options
    visible: false
    items:
      - text: "Advanced"
```

```java
@OnStepEnter("edit")
ControllerResult configureVisibility(ControllerContext context) {
    boolean show = "admin".equals(context.getString("actor.role"));
    return context.stay()
            .setStep(VisibilityPatch.visible("advanced-options", show));
}
```

Visibility overrides belong in local context and therefore follow the
current scenario frame. Precedence is `__ui.visible.<id>` over `visibleWhen`
over the static `visible` default.

YAML `visibleWhen` supports only presence (`filled` / `empty`) on
`{ key, filled|empty: <boolean> }`. Loaders reject `eq`, `neq`, `isTrue`,
and `isFalse`. For value-based conditions, patch visibility or expose a
presence flag from `@ScenarioLoad`:

```java
@ScenarioLoad("taskHeader")
Map<String, Object> loadHeader(LoaderContext ctx) {
    boolean hasNumber = ctx.context().isFilled("task.numberText");
    return Map.of("ui.hasTaskNumber", hasNumber ? "yes" : "");
}
```

```yaml
visibleWhen:
  key: ui.hasTaskNumber
  filled: true
```

`Boolean.FALSE` counts as filled in the engine. Use a blank string or omit
the overlay key to mean hidden; do not return `false` for a hide flag.

## Choice providers

Choice options come from a Spring bean implementing `ChoiceProvider`:

```java
@Component
@ChoiceSource("projects")
public class ProjectChoices implements ChoiceProvider {

    @Override
    public List<ChoiceOption> getOptions(ChoiceProviderContext context) {
        return projectService.list().stream()
                .map(project -> new ChoiceOption(
                        project.id().toString(),
                        null,
                        project.name()))
                .toList();
    }
}
```

The context is read-only and contains scenario id, step id, locale, and
scenario state. When the input declares `pagination`, it also carries
`page()` (0-based) and `pageSize()`. `pageSize() == 0` means return every
option; a positive size is a request for that one page. A provider that
still returns the full list keeps working: the engine slices it. A
provider that returns one page must override `count`, otherwise the default
count is the page size and pagination collapses to a single page.

Provider values must be stable and unique; labels may be literal or
localized. Providers must not perform transitions or mutate scenario state.

`count(context)` defaults to the number returned by `getOptions`. Override
it when loading all options just to count them would be expensive, when
`getOptions` returns a single page, or when the returned list is capped.

A choice input is not allowed to degrade into an empty screen. A `source`
with no registered provider, and a provider that returns a `null` or a
repeated option value, raise `ScenarioRuntimeException` naming the source,
the scenario, and the step. An empty list from a healthy provider is still a
normal answer and renders the `emptyState` text.

## Data loaders (`@ScenarioLoad`)

Steps may declare `load: <name>` in YAML. The matching `@ScenarioLoad("<name>")`
method on any Spring bean runs during **render**, not on step enter. Within one
dispatch the engine calls it at most once per frame/step and merges the returned
map as an **overlay** for rendering (`overlay → step → scenario → session`).
Overlay values are not persisted and are **not** visible to `@OnStepEnter`,
`@Action`, commit handlers, or `LoaderContext` reads (`step → scenario →
session`). Loader failures show the generic error toast (`scenario.error.generic`)
and are reported through `ScenarioDiagnostics` with kind `LOADER`; they do not
write `error.message` or skip enter hooks.

```java
@ScenarioLoad("tasksList")
Map<String, Object> tasksList(LoaderContext ctx) {
    long userId = (long) ctx.context().get("user.id");
    return Map.of("tasks.active.count", taskService.countActive(userId));
}
```

Only scalar `load: <name>` is valid YAML. Tab or page switches belong in the step
scope (`invoke` → `stay()` with a patch); the next render recomputes the overlay.

## Action counts

YAML `count: true` asks the engine to append ` (n)` to a scenario or invoke
button. The bundled `Countable` handles a child scenario whose start step is
a choice. Applications can provide additional Spring beans:

```java
@Component
public class PendingCount implements Countable {

    @Override
    public boolean supports(ScenarioAction action, CountContext context) {
        return action instanceof InvokeAction invoke
                && "open-pending".equals(invoke.name());
    }

    @Override
    public long count(ScenarioAction action, CountContext context) {
        return pendingService.count();
    }
}
```

When no `Countable` supports the action, the label stays as written — an
opt-in counter nobody implements is not an error. A `Countable` that throws
is a different matter: the failure is wrapped in `ScenarioRuntimeException`
naming the countable class, the action, and the current step, with the
original exception as the cause, instead of quietly rendering the button
without its number.

## Related guides

- [Getting started](getting-started.md)
- [Feedback](feedback.md)
- [Configuration](configuration.md)
- [Architecture](architecture.md)
- [API stability](api-stability.md)
