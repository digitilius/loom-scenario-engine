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

# Spring Boot CLI quickstart

This standalone Java 21/Spring Boot 4.1.4 application consumes
`scenario-engine-starter` through a Gradle composite build. It is not
included in the repository's root multi-project build and is not published
to Maven Central.

## Run

From the repository root:

```bash
./gradlew -p examples/quickstart compileJava
./gradlew -p examples/quickstart bootRun
```

Type a name, choose the numbered restart action, or type `quit`. No
`publishToMavenLocal` step is required.

## How the composite build is wired

`examples/quickstart` is its own Gradle build with its own settings file, and
it pulls the engine in with one line:

```gradle
// examples/quickstart/settings.gradle
includeBuild('../..')
```

`build.gradle` then declares the ordinary published coordinates:

```gradle
implementation 'online.digitilius.loom:scenario-engine-starter:0.2.0-SNAPSHOT'
```

Gradle substitutes that module for the local project, because the included
build publishes the group `online.digitilius.loom` and contains a
project named `scenario-engine-starter`. The version in the dependency line is
not used for matching, so the example always builds against the working tree —
without `publishToMavenLocal`, without a `mavenLocal()` repository, and
without a `-SNAPSHOT` ever leaving the machine. The composite build tracks the
repository’s current Gradle version (`0.2.1-SNAPSHOT` on `main`). Released
`0.2.0` starter artifacts are on Maven Central for consumers that do not use
`includeBuild`.

The relationship is one-directional. The root build does not `include` the
example, so `./gradlew projects` lists the four engine modules only; examples
are not published to Maven Central. Running the example needs the
`-p examples/quickstart` switch for the same reason.

## What it demonstrates

- `scenario-home.yaml` declares text input and a greeting step.
- `HomeScenarioController` binds the descriptor and handles restart.
- `ScenarioRuntimeConfiguration` supplies an in-memory store.
- `ScenarioEngineFactory` creates and caches a stateful engine per
  `instanceId`, in a cache bounded by `DEFAULT_MAX_ENGINES`.
- `CliScenarioRunner` uses the push integration:
  `InputEvent → ScenarioEngine → EngineResult → ScreenView`.
- Numbered controls keep `ScreenControl` typed until
  `InputEvents.from(...)`.

## Engine eviction

An engine is per `instanceId` and stateful, so a cache of engines is a cache
of live sessions. The factory keeps it bounded:

- lookups go through an access-ordered `LinkedHashMap`, and the least recently
  used engine is dropped once the cache exceeds `maxEngines`;
- `release(instanceId)` drops one engine explicitly, and `CliScenarioRunner`
  calls it in a `finally` block when the conversation ends;
- eviction and `release` run through `LruEngineProvider`, which can call
  `ControlBinding.unbind(instanceId)` when a binding is configured. The CLI
  paints numbered controls instead of tokens, so it does not pass a binding.

Eviction loses nothing: the stack lives in the `ScenarioStore`, and the next
engine created for the same id restores it. What it must not do is produce two
live engines for one id, which is why the cache is guarded by the factory
monitor and the CLI never dispatches concurrently.

Bounded lifetime is not optional on a real host. Without it, one engine per
conversation stays reachable for as long as the process runs.

The CLI intentionally does not use the blocking `ScenarioRenderer` API.
Bot, webhook, and UI adapters also receive independently arriving events and
should use the same push loop.

## Why the application creates the engine

The starter provides shared parsing, bootstrap, registry, input, choice, and
transition beans. It cannot decide:

- what host identity becomes `instanceId`;
- which persistence implementation to use;
- which locale/message resolver belongs to the session;
- whether root exit dismisses the host surface;
- how engines are cached and same-id events are serialized.

For those reasons there is no ready `ScenarioEngine` bean. The application
combines shared starter beans with `InMemoryScenarioStore`,
`ScenarioTransitionAlgorithmFactory.create()`, and
`SimpleAdapterContext.of(instanceId)`.

## Next

- [Getting started](../../docs/getting-started.md)
- [Scenario DSL reference](../../docs/scenario-dsl.md)
- [Controllers](../../docs/controllers.md)
- [Adapter kit](../../docs/adapter-kit.md)
- [Configuration](../../docs/configuration.md)
