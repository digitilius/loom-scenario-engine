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

# API stability

Core and starter artifacts `online.digitilius.loom:*` at **0.2.0** are on Maven
Central. This repository’s development version is `0.2.1-SNAPSHOT` until the
next release. `public` is still a promise to a host either way. Not every
public type is one: the runtime
is split across packages and several types are visible only because a sibling
package calls them.

This document says which types a host may depend on, what
`@InternalApi` means, and how the rest may change. The DSL has its own
compatibility statement in the
[Scenario DSL reference](scenario-dsl.md); this page is about Java types.

## Platform dependencies

The Spring Boot starters (`scenario-engine-starter`, `scenario-engine-max-starter`)
target Spring Boot **4.1.4**, Spring Framework **7.0.12**, and Jackson **3.1.9**
(`tools.jackson`). Raising those versions in `gradle/libs.versions.toml` is a
release-level compatibility decision, not a routine refresh.

## Stable surface

These are the types a host application is expected to use. They change with
a deprecation cycle, a `CHANGELOG.md` entry, and a migration note.

| Area | Types |
|------|-------|
| Runtime | `ScenarioEngine`, `ScenarioTransitionAlgorithmFactory`, `InputEvent`, `EngineResult`, `HostEffect` |
| Runtime identity | `ScenarioAdapterContext`, `ScenarioRuntimeContext` |
| Diagnostics | `ScenarioDiagnostics`, `NoOpScenarioDiagnostics`, `ScenarioFailure`, `ScenarioDispatchContext`, `ScenarioMdc`, `CompositeScenarioDiagnostics` |
| Controllers | `@ScenarioController`, `@ScenarioDescriptor`, `@OnStepEnter`, `@OnStepExit`, `@Action`, `@ChoiceSource`, `ControllerContext`, `ControllerResult`, `VisibilityPatch`, `ScenarioContext` |
| Model | everything in `model`, `model.action`, `model.dsl`, `model.fragment`, `model.text` |
| Adapter kit | everything in `adapter`, plus `i18n.ScenarioRenderContext` and `i18n.ScenarioMessageResolver` |
| Choice contexts | `engine.ChoiceProviderContexts` — build a `ChoiceProviderContext` to drive a `ChoiceProvider` from a host test |
| Blocking renderer | `render.ScenarioRenderer`, `render.ResumeDecision`, `render.ScriptExhaustedException` |
| Input and validation | `input.InputParser`, `input.InputParserRegistry`, `input.ParseResult`, `validation.InputValidator`, `validation.InputValidatorRegistry`, `validation.InputValidationRules`, `validation.ValidationResult`, `validation.ValidationErrorKeys` |
| Failures | `parse.ScenarioParseException`, `engine.ScenarioRuntimeException` |
| Document diagnostics | `parse.ScenarioDocuments`, `parse.FragmentLoadResult`, `parse.DiagnosticCode`, `parse.DiagnosticSeverity`, `parse.ValidationIssue`, `parse.ValidationReport` |

`CallBuilder`, `ReturnContext`, `@OnReturn`, `ContextKey`, `ContextScope`,
and `ScopeView` are public and used by controllers on this branch. They are
not in the table yet. Use `setSession` / `setScenario` / `setStep` on `ControllerResult`
for context writes. YAML `details.globalTarget` is rejected at load; use `details.as`
(see `ChoiceDetailsDefinition.as()`). The Java accessor `globalTarget()` on
`ChoiceDetailsDefinition` remains for reading legacy documents parsed elsewhere.

### Removed (not stable)

These types or methods existed on earlier branches but are **not** part of DSL 2.2
and must not be used in new code:

| Removed | Replacement |
|---------|-------------|
| `choice.Countable`, `CountContext`, bundled `ListOrEnumCountable` | `@ScenarioLoad` overlay + button `textKey` / `args` (see [Controllers](controllers.md#button-counters)) |
| `ControllerResult.withLocal`, `withGlobal`, `*WithLocalPatch` / `*WithGlobalPatch` factories, `withPatch` | `setStep` / `setScenario` / `setSession` / `set` / `unset`; seed a child with `CallBuilder.with` |
| `LoaderContext.global()` / `local()` | `LoaderContext.context()` |

### SPI

Interfaces a host implements. A new method added to one of them arrives as a
`default` method, so an existing implementation keeps compiling:

| SPI | Purpose | Guide |
|-----|---------|-------|
| `store.ScenarioStore` | Persist a stack per `instanceId` | [Configuration](configuration.md#bundled-stores) |
| `choice.ChoiceProvider` | Resolve and count dynamic choice options | [Scenario DSL reference](scenario-dsl.md) |
| `choice.ChoiceOptionsResolver` | Replace the whole option resolution strategy | [Architecture](architecture.md#extension-points) |
| `i18n.ScenarioMessageResolver` | Resolve message keys | [Configuration](configuration.md#localization) |
| `adapter.ControlBinding` | Map typed controls to host payloads | [Adapter kit](adapter-kit.md) |
| `adapter.HostEffectSink` | Deliver host-owned side effects | [Feedback](feedback.md) |
| `adapter.ClasspathAssets` | Load classpath media for a render | [Adapter kit](adapter-kit.md) |
| `bootstrap.ScenarioDefinitionContributor` | Register generated definitions during bootstrap | [Architecture](architecture.md#extension-points) |
| `engine.ScenarioDiagnostics` | Observe dispatch and failures without logging inside the engine | [Configuration](configuration.md#diagnostics) |

The counting SPI (`choice.Countable`, `CountContext`, and the bundled
`ListOrEnumCountable` bean) is not part of DSL 2.2. `ScenarioEngine`
constructors no longer accept `List<Countable>`. Show button badges with a
`@ScenarioLoad` overlay and `textKey` / `text` plus `args` (see
[Controllers](controllers.md#button-counters)).

### Loading YAML yourself

`parse.ScenarioYamlLoader` is part of the stable surface and is `final`. A host that
generates scenarios, stores them in a database, or validates them in a
deployment tool needs a supported way to turn a document into a
`ScenarioDefinition`, and this is it:

```java
ScenarioDefinition definition =
        new ScenarioYamlLoader().load(inputStream, "catalog/scenario-order.yaml");
```

The `source` label appears in every error message, so name the file,
classpath location, or database row the document came from. A loader
instance is not thread-safe; create one per load.

`ScenarioYamlLoader.load` stays fail-fast and still returns a
`ScenarioDefinition`. A document failure throws `ScenarioParseException`
whose `getMessage()` is the historical phrase. The same exception also
exposes `getCode()`, `getSource()`, `getPointer()`, `getHint()`, and
`getIssue()`. `DiagnosticCode` names are the stable catalog. Collect-all reporting is
`ScenarioDocuments.validate` / `validateYaml`, which return `ValidationReport`
with ordered `ValidationIssue` rows. Load fragment files or directories with
`ScenarioDocuments.loadFragments` (returns `FragmentLoadResult` with a
`FragmentRegistry` and report), `loadFragmentsYaml` (same result from a
string), or `validateFragments` (report only), then pass
the registry into `validateYaml` / `validate` when scenarios reference
fragments. `ScenarioDocuments` does not start Spring and does not invoke
controllers; bootstrap checks that need Java beans remain fail-fast on
`ScenarioYamlLoader.load` / hot deploy.

`parse.ScenarioRegistry` is a stable bean to *read* — `find`, `require`,
`requireRoot`, `definitions`, `getRootScenarioId`. Its mutating methods are
internal, because writing to the registry from application code skips the
validation bootstrap performs and races with dispatch.

## What `@InternalApi` means

`online.digitilius.loom.engine.annotation.InternalApi` marks a type or
a member that is public only because the engine spans several packages. It
may be renamed, moved, given different parameters, or deleted in any minor
release, with no deprecation cycle and no migration note.

The annotation has `CLASS` retention: it is visible to javadoc, to a
decompiler, and to a bytecode-level linter, and costs nothing at runtime.

Internal today:

- the whole `registry` package: `ScenarioHandlerRegistry`,
  `ScenarioControllerRegistry`, `ScenarioHandlerMethod`;
- `bootstrap.ScenarioHandlerIndexBuilder`;
- `engine.ScenarioTransitionAlgorithm`, `engine.ContextHelper`,
  `engine.ChoicePagination`, `engine.ScenarioRenderContexts`;
- `controller.HandlerMethodSupport`;
- `markup.MarkupParser`;
- in `parse`: `FragmentYamlLoader`, `ScenarioDirectoryLoader`,
  `FragmentDirectoryLoader`, `FragmentResolver`, and the mutating methods of
  `ScenarioRegistry` (`register`, `replace`, `replaceOrRegister`,
  `setRootScenarioId`, `freeze`).

Types that are already package-private — `NavigationExecutor`,
`RenderModelBuilder`, `ScenarioActionParser`, `ScenarioYamlFactory`,
`ClasspathFragmentLoader`, and the parser helpers extracted from
`ScenarioYamlLoader` — carry no marker; the compiler is the marker.

## How the rest changes

1. A change to the stable surface is announced in `CHANGELOG.md` under
   `Added`, `Changed`, or `Migration notes`, and a removal is preceded by one
   release with `@Deprecated`.
2. A change behind `@InternalApi` needs none of that. It is still described
   in `CHANGELOG.md` when a host can observe it through behaviour.
3. A new SPI method arrives as a `default` method. An SPI method is removed
   only in a major release.
4. Renaming a parameter is source-compatible for Java and binary-compatible
   everywhere, but it breaks a Kotlin call that uses named arguments. Such
   renames are listed in `Migration notes`.
5. Accepted YAML, its defaults, and stable runtime semantics are versioned
   separately by the DSL version in
   [Scenario DSL reference](scenario-dsl.md).

Until 1.0 the surface above is what the project intends to keep, not a
frozen contract: a defect in a stable type is fixed even when the fix is
observable.

## Experimental validate module

`scenario-engine-validate` is **experimental** and pre-1.0. It is **not**
published in the Maven Central 0.2.0 aggregation. CLI flags and JSON envelopes
may change in minor versions. L4 dry-run constructs a
`ScenarioEngine` without Spring and registers stubs through types marked
`@InternalApi`: mutating methods of `parse.ScenarioRegistry`
(`register`, `setRootScenarioId`), `registry.ScenarioHandlerRegistry`,
`registry.ScenarioHandlerMethod`, and
`engine.ScenarioTransitionAlgorithmFactory.forTesting`. Those calls stay
inside the validate module. Hosts should keep using `ScenarioDocuments`
and `ScenarioYamlLoader` for L0–L2. `BindingCatalog.check`, `DryRun`,
`DryRunReport`, `DryRunException`, and `ValidationJsonFormat` are the
experimental L3/L4 entry points used by `loom-validate` and authoring MCP.

## Experimental MCP module

`scenario-engine-mcp` is **experimental** and pre-1.0. It is **not**
published in the Maven Central 0.2.0 aggregation. Tool names, resource URIs,
runtime error codes, and embedding APIs may change in minor versions without
the core deprecation cycle. `loom-mcp-authoring` is a stdio MCP server over
the official SDK 2.2 legacy handshake. It depends on `scenario-engine` and
`scenario-engine-validate`. Runtime embedding uses `LoomMcpRuntime`,
`LoomMcpEngineFactory`, `LoomMcpLimits`, and `LoomMcpServer.start`. The host
supplies the registry, store, engine factory, and controllers. There is no
HTTP servlet transport in this module on `main`. Operational detail:
[MCP stdio servers](mcp.md).

## Experimental Max modules

`scenario-engine-max` and `scenario-engine-max-starter` ship on Maven Central
with the core artifacts but are **experimental** and pre-1.0. Types under
`online.digitilius.loom.max` and `…autoconfigure.max` may change in
minor releases without the deprecation cycle described above for the core
engine. Production hosts should pin versions and read release notes before
upgrading the Max stack. Integration patterns are documented in
[examples/cafe](../examples/cafe/README.md) and
[Configuration](configuration.md#max-messenger-adapter-scenario-engine-max-starter).

## Hot deploy

`bootstrap.ScenarioHotDeployer` replaces a scenario in a running
application, after bootstrap has frozen the registries. It is a `@Component`
of the engine's own scan, so a host injects it like any other bean.

```java
@Service
class ScenarioDeployService {

    private final ScenarioHotDeployer deployer;

    ScenarioDeployService(ScenarioHotDeployer deployer) {
        this.deployer = deployer;
    }

    void deploy(String yaml, Object controller) {
        ScenarioDefinition definition = deployer.parse(yaml);
        deployer.deploy(definition, controller);
    }
}
```

The four entry points:

| Method | Effect |
|--------|--------|
| `parse(String)` | Parses YAML into a `ScenarioDefinition` without touching any registry |
| `deployYaml(String)` | Parses and deploys in one call |
| `deploy(ScenarioDefinition)` | Replaces the definition. The controller, handlers, loaders, and json allowlist stay as they are |
| `deploy(ScenarioDefinition, Object)` | Replaces the definition, the controller, and that scenario's handlers. Indexes `@ScenarioLoad` methods declared on the controller and adds the controller's package to the `ContextCodec` allowlist. A null controller is rejected before anything is published |

What the engine guarantees:

- **One snapshot per publication.** Definition, controller, and the four
  handler maps of a scenario are published together with the loader map, as
  one immutable snapshot. Deploys are serialized. A dispatch pins the
  snapshot that was current when it started, so it sees either the whole
  previous version or the whole new one: the new document is never served
  by the previous controller, and enter, exit, action, and return handlers
  are never mixed across versions. The pin is cleared when the dispatch
  returns or throws.
- **A failed deploy publishes nothing.** Model checks, call targets, choice
  sources, `load` names, commit actions, and `@OnStepEnter` / `@OnStepExit`
  step ids run before the snapshot is swapped. So does handler indexing. A
  failure, including a bad handler signature or an enter/exit step id that
  does not match the definition, leaves the previous definition, controller,
  handlers, loaders, context keys, and allowlist serving.
- **Fragments come from bootstrap.** `parse` expands `fragment:` against the
  frozen fragment registry. A hot-deployed document cannot introduce a new
  fragment; add it to the classpath and restart.

Checks that fail the deploy, in addition to the bootstrap choice and call
checks:

- `load:` names a loader that is not already registered and is not declared
  on the controller passed to the two-argument `deploy`.
- `input.commit` does not resolve on the handlers being published, the commit
  handler signature does not match the input type, or an `invoke` references a
  value-parameter action. For the two-argument form those are the new
  controller's actions, then the generic controller. For the one-argument form
  they are the handlers already serving that scenario, then the generic
  controller.
- The controller declares `@ScenarioLoad` with a name already owned by a
  different class. The same name on the same user class is replaced with
  the new instance. Loaders the new controller does not declare are left
  in place.

What it does not do:

- It does not migrate sessions. A stored stack pointing at a step the new
  definition no longer has raises `ScenarioRuntimeException` on the next
  dispatch. Delete or migrate the affected instances with
  `ScenarioStore.delete(instanceId)`, as described in
  [Configuration](configuration.md#stale-persisted-state).
- It does not register a *new* choice provider or a new fragment. Only
  definitions, controllers, that controller's loaders, and an additive
  allowlist package are applied at runtime.
- It does not remove packages from the json allowlist. A controller whose
  package name contains a dot contributes that package; packages already
  allowed stay allowed. A one-argument `deploy` does not change the
  allowlist.

A scenario deployed with `deploy(definition, controller)` is indexed exactly
like a bootstrap controller: handlers inherited from a superclass or an
interface default method are registered, and a Spring-proxied controller is
indexed by its user class.

## Related guides

- [Getting started](getting-started.md)
- [Controllers](controllers.md)
- [Configuration](configuration.md)
- [Architecture](architecture.md)
- [Validate scenario YAML](validate.md)
- [MCP stdio servers](mcp.md)
