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

# Architecture

This guide describes contributor-level bootstrap and runtime structure. It
is not a second DSL specification; accepted YAML is defined in
[Scenario DSL reference](scenario-dsl.md).

## Modules

```text
scenario-engine
├── YAML model and parser
├── controller and choice contracts
├── scenario runtime and persistence SPI
└── channel-neutral adapter kit

scenario-engine-starter
└── Spring Boot auto-configuration metadata and activation

scenario-engine-max
└── Max messenger adapter (experimental, pre-1.0)

scenario-engine-max-starter
└── Max adapter Spring Boot auto-configuration (experimental)

scenario-engine-validate
└── loom-validate CLI (L0–L4 YAML checks; experimental, not in 0.2.0)

scenario-engine-mcp
└── MCP stdio: loom-mcp-authoring + runtime embedding (experimental, not in 0.2.0)

examples/quickstart
└── standalone composite-build consumer (not a published module)

examples/cafe
└── CLI, Telegram, and Max demo host (not a published module)
```

The core package remains independent of a particular messaging or UI
channel. The starter adds Spring discovery and lifecycle but does not choose
a store or create per-user engines.

`scenario-engine-validate` depends on `scenario-engine` only. It wraps
`ScenarioDocuments` as the `loom-validate` process for agents, pre-commit,
and CI. It does not start Spring and does not load application controllers.
L3 binding catalogs and L4 dry-run are implemented in this module. Usage, exit
codes, and output formats are in [Validate scenario YAML](validate.md).

`scenario-engine-mcp` depends on `scenario-engine` and
`scenario-engine-validate`. Authoring stdio (`loom-mcp-authoring`) exposes
validate/spec tools and classpath resources. Runtime stdio is embedded by the
host via `LoomMcpRuntime` and `LoomMcpServer.start`; it does not start Spring.
There is no HTTP transport in this module. Details:
[MCP stdio servers](mcp.md).

## Bootstrap

Spring Boot imports `EngineConfiguration`, which scans the engine
infrastructure. The host application's component scan discovers its
`@ScenarioController` beans; bootstrap then reads them from the application
context.

```mermaid
flowchart TD
    Refresh[Application context refreshed]
    Fragments[Load classpath fragments]
    Controllers[Find scenario controllers]
    Descriptors[Load and parse descriptors]
    Contributions[Apply definition contributors]
    Handlers[Index enter, exit, and action handlers]
    Choices[Index choice providers]
    Validate[Validate root and choice sources]
    Freeze[Freeze bootstrap registries]

    Refresh --> Fragments
    Fragments --> Controllers
    Controllers --> Descriptors
    Descriptors --> Contributions
    Contributions --> Handlers
    Handlers --> Choices
    Choices --> Validate
    Validate --> Freeze
```

Sequence details:

1. Classpath fragments are loaded and the fragment registry is frozen.
2. Each non-generic controller must have a descriptor.
3. YAML is parsed after fragment expansion.
4. Controller id and scenario id are compared.
5. `ScenarioDefinitionContributor` beans may register generated or external
   definitions and associated controllers.
6. Handler methods are validated and indexed by scenario plus step/action.
7. `@ChoiceSource` beans are indexed and every choice source is checked.
8. The configured root is required unless the check is disabled.
9. Definition, controller, handler, and choice registries are frozen.

Bootstrap is fail-fast. A partially valid scenario set is not exposed as a
running application.

The generic controller is indexed under a fallback scope. Dedicated
scenario handlers always win. Handler discovery walks the class hierarchy, so
methods inherited from a superclass or a `default` method of an interface are
indexed, and a Spring-proxied controller is indexed by its user class.

`bootstrap.ScenarioHotDeployer` may replace one scenario definition, its
controller, and that scenario's handler index after the initial freeze;
ordinary registration remains bootstrap-only. The two-argument form also
indexes `@ScenarioLoad` methods on the controller it is given and adds that
controller's package to the `ContextCodec` allowlist. Publication is one
immutable snapshot. A dispatch pins the snapshot it started with, so it sees
either the whole previous version or the whole new one, and a failed index
or validation leaves the previous snapshot in place. The contract is
documented in [API stability](api-stability.md#hot-deploy).

## Runtime assembly

Shared beans are safe to inject into an application-owned factory:

```text
ScenarioRegistry
ScenarioTransitionAlgorithmFactory
ChoiceOptionsResolver
InputParserRegistry
InputValidatorRegistry
ScenarioDiagnostics           ← starter composite, or NoOpScenarioDiagnostics fallback
ScenarioStore                 ← application bean
ScenarioAdapterContext        ← per instance
             │
             ▼
       ScenarioEngine         ← stateful per instance
```

The application defines:

- how a host identity maps to `instanceId`;
- which store persists stacks;
- locale and message resolution;
- root-exit behavior;
- engine caching and same-id event serialization;
- callback bindings and host effects;
- optional `ScenarioDiagnostics` (the starter wires SLF4J, MDC, and Micrometer).

See [Configuration](configuration.md).

## Dispatch lifecycle

```mermaid
sequenceDiagram
    participant Host
    participant Engine as ScenarioEngine
    participant Store as ScenarioStore
    participant Controller
    participant Adapter

    Host->>Engine: dispatch(InputEvent)
    Engine->>Store: find(instanceId) on first dispatch
    alt no stored stack
        Engine->>Engine: create root frame
    end
    Engine->>Controller: enter/action/exit handlers as needed
    Engine->>Engine: apply transition and context patches
    Engine->>Store: save(instanceId, stack)
    Engine-->>Adapter: EngineResult
    Adapter->>Adapter: apply effects, compose, bind
    Adapter-->>Host: paint or close
```

The first push dispatch restores an existing stack without prompting, or
creates the configured root frame. The blocking renderer path has a separate
resume prompt based on the scenario's `resumable` flag.

Input event paths:

- render event: render current state;
- text input: parse, validate, store locally, optionally follow `next`;
- choice input: re-resolve options, validate value, store or open details;
- callback input: apply the typed navigation or invoke action.

Every state-changing dispatch saves the resulting stack before returning
the render result. The engine object then retains that stack in memory.

## Navigation and hooks

The stack contains one frame per called scenario:

```text
root frame
    └── child frame
            └── current child frame
```

Each frame owns scenario id, current step, step scope, scenario scope,
calling step, and an enter guard. The session scope belongs to the stack.

Normal navigation order:

```text
current exit hook
    → transition
    → destination enter hook
    → render
```

`goto` stays in one frame. `scenario`/`CALL` pushes a frame. `EXIT` pops
without data. `COMPLETE` pops and applies returned data to the caller by the write rules in
[Scenario DSL §8.2](scenario-dsl.md#82-context-scopes-and-writes). `cancel`
clears the frames and creates the root frame; the session scope survives it.
Only `dismissOnRootExit=true` ends the session and drops the session scope
too.

Every path that leaves a step runs its exit hook exactly once, and a `FAIL`
returned there vetoes the transition. Transition depth is bounded, so a cycle
of enter hooks or skipped input steps raises `ScenarioRuntimeException`
instead of recursing without an end.

Controller result behavior differs by hook; the authoritative matrix is in
[Controllers](controllers.md#hook-effect-matrix).

## Render pipeline

The render pipeline runs in this order:

1. the effective inherited header rows and image are resolved and the
   interaction mode is derived;
2. header, body, and action rows are filtered by visibility overrides;
3. the input render is built: options, pagination, adapter default, prompt,
   and empty state;
4. header rows and then body rows are rendered into text blocks and fields
   with context values and localized text, and current-frame inline feedback
   fills the `toast` placeholder or is prepended when there is none;
5. action button labels are rendered (counters come from load overlays and
   button `args`, not a separate counting SPI);
6. bubble, callback, and sticker feedback becomes a list of host effects.

Step 6 happens in `ScenarioEngine`, around the model built by
`RenderModelBuilder`.

The result is a `RenderModel`, which has no host callback tokens and does not
load host media. `ScreenView` then loads classpath assets, preserves body
segment types, and creates a typed `ScreenKeyboard`.

The host may bind controls to opaque tokens, but tokens never cross into the
engine. See [Adapter kit](adapter-kit.md).

Above that boundary, `ChannelCapabilities` describes each channel's limits and
supported formatting. `KeyboardPacker`, `TextStyleDegradation`, and
`FeedbackDegradation` apply those limits without changing engine types.
`EngineProvider` / `LruEngineProvider` cache stateful engines per
`instanceId`, unbind control tokens on eviction, and optional host hooks
release adapter-local state.

## Persistence and serialization boundary

`ScenarioStore` persists the complete stack snapshot by `instanceId`.
Context values therefore need to be compatible with the selected store's
serialization strategy.

The store SPI is intentionally small and has no version/CAS parameter.
Atomic store methods do not make a whole dispatch transaction atomic.
Same-id dispatch serialization belongs to the engine factory/host boundary.

The bundled stores and their exact guarantees are documented in
[Configuration](configuration.md#bundled-stores).

## Extension points

| Extension | Purpose |
|-----------|---------|
| `ScenarioDefinitionContributor` | Register generated or external definitions during bootstrap |
| generic `@ScenarioController` | Fallback behavior for runtime-provided scenarios |
| `ChoiceProvider` | Resolve dynamic choice options |
| `ScenarioStore` | Persist stack state |
| `ScenarioAdapterContext` | Supply localization and runtime identity |
| `ControlBinding` | Map typed controls to host payloads |
| `EngineProvider` | Cache one engine (or host object) per `instanceId` with LRU eviction |
| `HostEffectSink` | Deliver host-owned side effects |
| `ScenarioDiagnostics` | Observe dispatch and failures; the engine does not log |

Keep business I/O in controllers/providers and host-specific I/O in the
adapter. New YAML behavior belongs in the parser/model/runtime together with
an updated DSL reference and migration analysis.

## Documentation ownership

- YAML syntax and runtime semantics: [Scenario DSL reference](scenario-dsl.md)
- Collect-all YAML checks without Spring: [Validate scenario YAML](validate.md)
- Agent MCP (authoring and runtime stdio): [MCP stdio servers](mcp.md)
- Controller API: [Controllers](controllers.md)
- Host boundary: [Adapter kit](adapter-kit.md)
- Beans, properties, stores: [Configuration](configuration.md)
- Toast, quote, sticker lifecycle: [Feedback](feedback.md)
- Supported Java types, `@InternalApi`, hot deploy:
  [API stability](api-stability.md)
- Runnable integration: [Quickstart](../examples/quickstart/README.md),
  [Cafe demo](../examples/cafe/README.md)
