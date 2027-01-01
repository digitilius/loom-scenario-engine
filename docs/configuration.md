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

# Configuration

The Spring Boot starter configures shared Scenario Engine infrastructure.
The host application configures state, runtime identity, and channel policy.

## Starter-provided infrastructure

Adding `scenario-engine-starter` activates auto-configuration when the core
engine is present. `EngineAutoConfiguration` imports `EngineConfiguration`
(component scan) when the application has not already registered that
`@Configuration` class. `ScenarioDiagnosticsAutoConfiguration` is a separate
auto-configuration (ordered after the engine) so diagnostics still wire when
the host imports `EngineConfiguration` manually while the starter remains on
the classpath.

Shared beans include:

- scenario, controller, handler, fragment, and choice registries;
- descriptor and fragment bootstrap;
- `ScenarioTransitionAlgorithmFactory`;
- `ChoiceOptionsResolver`;
- default input parser and validator registries;
- `ScenarioDiagnostics` (SLF4J and optional Micrometer listeners).

Bootstrap loads classpath fragments, loads descriptors attached to
controllers, indexes handlers and choice providers, validates references,
checks the root when required, and freezes the registries.

After the freeze, the one supported way to change a scenario without a restart
is the `ScenarioHotDeployer` bean. It replaces a definition, and optionally its
controller, in registries that stay safe to read during the swap, and it
re-runs the bootstrap check that every `input.source` has a registered
`ChoiceProvider`. Its guarantees and limits are documented in
[API stability](api-stability.md#hot-deploy).

The starter does not provide:

- `ScenarioStore`;
- `ScenarioEngine`;
- `ScenarioAdapterContext`;
- `ControlBinding`;
- `HostEffectSink`.

Those types depend on application session identity, persistence,
localization, and host APIs. A complete factory is shown in
[Getting started](getting-started.md#provide-a-store-and-runtime-factory).

## Properties

```properties
scenario.engine.root=home
scenario.engine.require-root=true
```

| Property | Default | Meaning |
|----------|---------|---------|
| `scenario.engine.root` | `home` | Root scenario id used for initial state and cancel |
| `scenario.engine.require-root` | `true` | Fail bootstrap when the configured root is absent |

Setting `require-root=false` only defers the root check. Dispatch still
requires a root when it needs to initialize or cancel a stack.

### Max messenger adapter (`scenario-engine-max-starter`)

Experimental pre-1.0 adapter for the Max messenger. Properties use the
`loom.max` prefix (see Spring Boot metadata in `scenario-engine-max-starter`).
Typical settings:

```properties
loom.max.enabled=true
loom.max.token=${MAX_BOT_TOKEN:}
loom.max.mode=polling
```

Webhook mode, rate limits, trust store for API TLS, and image caching are
documented on the starter metadata and in the
[cafe demo](../examples/cafe/README.md#max-vk-messenger).

## Runtime identity

Every engine receives a `ScenarioAdapterContext`. Its
`ScenarioRuntimeContext.instanceId()` is the persistence key for one
independent conversation.

```java
SimpleAdapterContext context = SimpleAdapterContext.of(instanceId);
```

Use a stable, non-blank id derived from host identity, for example a tenant,
channel, and conversation tuple. Do not share one id between unrelated
users.

`SimpleAdapterContext` uses passthrough message resolution and
`dismissOnRootExit=false`. A production adapter can provide its own:

```java
ScenarioRuntimeContext runtime = new ScenarioRuntimeContext() {
    @Override
    public String instanceId() {
        return instanceId;
    }

    @Override
    public boolean dismissOnRootExit() {
        return overlaySession;
    }
};
```

With `dismissOnRootExit=true`, exiting the last frame returns
`EngineResult.Done`. Otherwise root exit restarts the root scenario.

## Session state and cancel

The global context belongs to the session, not to a frame. `cancel` (and root
`complete`, and root `exit` without `dismissOnRootExit`) drops every frame and
restarts the root scenario, but keeps the global context. Only
`dismissOnRootExit=true` ends the session and clears the global context as
well. Host values that must not survive a cancel belong to the frame context.

All of these paths run `@OnStepExit` of the current step exactly once, so a
handler that patches context or calls out to the host is not applied twice
when the root scenario completes or exits.

## Reading and writing context

`ScenarioStack.globalContext()` and `ScenarioInstance.context()` return
read-only live views. Reads see every later write, and every mutating method of
the returned map throws `UnsupportedOperationException`, so no holder of a stack
can change engine state behind a transition.

Write through the explicit mutators:

```java
stack.putGlobal("session.user", userId);
stack.putAllGlobal(Map.of("space.id", spaceId));
stack.top().putLocal("task.title", title);
stack.top().putAllLocal(Map.of("task.points", 5));
```

Inside a controller, prefer scoped writes on `ControllerResult`
(`stay().setSession(...)`, `gotoStep(...).setScenario(...)`) over writing to a stack:
the engine applies them as part of the transition.
The stack mutators are meant for the host code that seeds a session before the first dispatch.

`ScenarioStack.snapshot()` returns a `StackSnapshot` that is a real copy, not a
view: later writes to the stack do not reach it, and the same holds for the
frames it carries. Stores persist snapshots, which is why a stored session is
never aliased to a live stack.

Public model records — `ScenarioDefinition`, `ScenarioStep`, `ScenarioRow`,
`PollDefinition`, `RenderModel` (including the inner lists of `actionRows`),
`InputRender`, `PollRender`, `StackSnapshot` — copy every collection they are
given and expose it read-only. Building a definition programmatically from a
mutable list is therefore safe, and element order is preserved so buttons and
poll options render in the declared order.

## Stale persisted state

A persisted stack points at a scenario and a step by id. When a YAML edit
removes or renames a step that a stored session still references, the engine
throws `ScenarioRuntimeException` naming the scenario and the step instead of
silently cancelling the session. Clearing that state is the host's job: call
`ScenarioStore.delete(instanceId)` for the affected instances, or migrate the
stored ids, as part of rolling out the new definitions.

## Failures the engine reports

The runtime does not hide host defects behind an unchanged screen. Two cases
that used to render silently now stop the dispatch:

- a choice input whose `source` has no registered `ChoiceProvider`, or whose
  provider returns duplicate or `null` option values, raises
  `ScenarioRuntimeException` naming the source, the scenario and the step,
  instead of rendering an empty option list. An empty list returned by a
  healthy provider is still a valid, silent result and renders the
  `emptyState` text;
- `InputEvent.CallbackInput` with a `null` action raises
  `IllegalArgumentException`: mapping the adapter payload to a
  `ScenarioAction` is the adapter's responsibility.

`ScenarioEngine.run` ends its loop normally when the renderer throws
`ScriptExhaustedException` (an `IOException` subtype from the `render`
package). Any other `IOException` propagates to the caller.

## Engine lifetime and concurrency

`ScenarioEngine` is stateful. After first dispatch it keeps the loaded stack
in the engine object. Calls to the same object are serialized, but separate
engine objects are not coordinated even when they use the same
`instanceId`.

Recommended host rules:

1. Keep at most one active engine object per `instanceId`, or serialize all
   dispatches for that id externally.
2. Do not create a new engine for every simultaneous webhook delivery.
3. Evict cached engines only after their events are drained; the next engine
   will restore from the store.
4. Select a store whose cross-instance concurrency matches the host.

The [quickstart factory](../examples/quickstart/README.md#engine-eviction)
shows the smallest form of rules 1 and 3: one engine per id, an access-ordered
cache bounded by a maximum size, and an explicit `release(instanceId)` for a
finished conversation. Evicting an engine costs nothing, because the next one
restores its stack from the store; the same place should call
`ControlBinding.unbind(instanceId)`, since the tokens of a released engine
resolve to nothing useful and the binding is otherwise a second per-instance
map that never shrinks.

## Bundled stores

### In-memory

```java
ScenarioStore store = new InMemoryScenarioStore();
```

`InMemoryScenarioStore`:

- keeps snapshots only in the current JVM;
- loses all state on restart;
- returns defensive stack copies, so a stored session is never aliased to a
  live stack;
- keeps sessions in a `ConcurrentHashMap`, so concurrent `find`, `save` and
  `delete` for different instance ids are safe;
- never evicts anything.

It still does not coordinate two engine objects dispatching the same
`instanceId`: the map is concurrent, a load-transition-save round trip is not.
Use it for a single-threaded CLI, examples, or externally serialized local
development. It is not a production distributed store.

### File

```java
ScenarioStore store = fileScenarioStoreFactory.create(
        Path.of("var/scenario-state.json"));
```

`new FileScenarioStore(path)` is deprecated: empty json allowlist, with a WARN
on construction. Enums and simple types still round-trip. Json POJO restore
needs the bootstrap `StackSnapshotCodec` (`FileScenarioStoreFactory` or
`new FileScenarioStore(path, stackSnapshotCodec)`).

`FileScenarioStore`:

- stores every instance in one JSON file;
- serializes each store operation by normalized file path across store
  objects in the same JVM;
- writes a temporary file and uses atomic replacement when supported by the
  filesystem;
- creates the parent directory when needed.

It does not provide:

- locking across processes or JVMs;
- a transaction spanning an engine's load, transition, and save;
- distributed consistency or conflict detection.

Two engine objects concurrently dispatching the same instance can therefore
overwrite each other's work even with the file store. Use one engine per id
and one process for this implementation.

### Custom store

Implement `ScenarioStore` for database or distributed persistence:

```java
public interface ScenarioStore {
    Optional<ScenarioStack> find(String instanceId);
    void save(String instanceId, ScenarioStack stack);
    void delete(String instanceId);
}
```

The implementation should persist complete stack snapshots, isolate stored
objects from caller mutation, and define how same-id dispatches are
serialized. For optimistic concurrency, coordinate at the host dispatch
boundary because the current store SPI does not carry a version token.

Inject `StackSnapshotCodec` and persist `write(snapshot)` / `read(json)` so
typed values and the json allowlist match `FileScenarioStore`. Do not copy
the file store's JSON mapping.

## Localization

`SimpleAdapterContext` leaves keys unchanged. A localized host supplies a
`ScenarioRenderContext` with locale and `ScenarioMessageResolver`, then
combines it with its runtime context:

```java
ScenarioAdapterContext adapterContext = new SimpleAdapterContext(
        renderContext,
        runtimeContext);
```

The same render context should be passed to `ScreenView.compose(...)` so
choice labels and pagination controls resolve consistently.

The engine resolves error-toast copy through the same resolver:

- `scenario.input.parse-error` (`ScenarioEngine.PARSE_ERROR_MESSAGE_KEY`) after
  input parsing fails
- `scenario.error.generic` (`ScenarioEngine.GENERIC_ERROR_MESSAGE_KEY`) after
  a handler throws, a loader fails, or an invoke/commit action is unknown
- validation keys under `scenario.input.validation.*` after rule failures

Add those keys to the host bundles. Without a render context, without a
resolver, or when the resolver echoes the key back, the engine falls back to
the English defaults (`PARSE_ERROR_MESSAGE`, `GENERIC_ERROR_MESSAGE`). User
failures are toasts; exception text is not written to context and not shown
on screen.

## Diagnostics

The engine does not log. A host implements `ScenarioDiagnostics` or uses the
starter composite. The factory that constructs `ScenarioEngine` should pass
the same instance the transition algorithm factory already holds.

When only `EngineConfiguration` is imported (no starter diagnostics
auto-configuration), `ScenarioDiagnosticsConfiguration` registers
`NoOpScenarioDiagnostics` as a `@Fallback` bean so `ScenarioTransitionAlgorithmFactory`
and application factories can inject `ScenarioDiagnostics`. When the starter’s
diagnostics auto-configuration runs, it replaces that fallback with the
composite below (ignoring `NoOpScenarioDiagnostics` for
`@ConditionalOnMissingBean`).

The starter, when it activates, registers:

- `Slf4jScenarioDiagnostics` — MDC keys from `ScenarioMdc` on dispatch start,
  removed on dispatch end; `WARN` for handler and unknown-action failures,
  `DEBUG` for business, parse, and validation failures. Logger name
  `online.digitilius.loom.engine`
- `MicrometerScenarioDiagnostics` — when a `MeterRegistry` bean exists: timer
  `scenario.dispatch` and counter `scenario.fail` tagged by `kind` only

Listeners must not throw. A composite isolates `RuntimeException` so
observability cannot change the scenario outcome. Do not put context maps or
raw input on the event. Optional `ScenarioRuntimeContext.channel()` and
`userId()` become MDC values when the host supplies them.

## Related guides

- [Getting started](getting-started.md)
- [Controllers](controllers.md)
- [Adapter kit](adapter-kit.md)
- [Architecture](architecture.md)
- [API stability](api-stability.md)
