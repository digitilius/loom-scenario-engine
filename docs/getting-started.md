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

# Getting started

Loom Scenario Engine requires Java 21. The published compatibility floor for
`scenario-engine-starter` is Spring Boot 4.1.4, Spring Framework 7.0.12, and
Jackson 3.1.9. The Spring Boot starter discovers
scenario controllers and provides the parser/runtime infrastructure. The
application still owns the state store, runtime identity, and engine
lifecycle.

## Add the dependency

The version in this repository is `0.2.1-SNAPSHOT`. Released **`0.2.0`**
artifacts (`scenario-engine`, `scenario-engine-starter`, `scenario-engine-max`,
`scenario-engine-max-starter`) resolve from Maven Central with
`online.digitilius.loom` coordinates. For source development, use a composite
build (below) or `publishToMavenLocal`. See [CHANGELOG](../CHANGELOG.md).

For source development, a Gradle composite build substitutes the local
project. The version is not used for matching:

```gradle
// settings.gradle
includeBuild '../loom-scenario-engine'
```

```gradle
dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter:0.2.0-SNAPSHOT'
}
```

Gradle matches the included build's `group` and project name against the
requested module, so `online.digitilius.loom:scenario-engine-starter`
resolves to the local `scenario-engine-starter` project. Nothing has to be
published to Maven local, and no repository entry changes. The
[quickstart](../examples/quickstart/README.md) is wired exactly this way.

A consumer that cannot include the build can run `./gradlew publishToMavenLocal`
in this repository and depend on `0.2.1-SNAPSHOT` from `mavenLocal()`. That
publishes only to the local Maven cache.

Consumers that do not composite the build can depend on Central **`0.2.0`**:

```gradle
repositories { mavenCentral() }
dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter:0.2.0'
}
```

## Manual `EngineConfiguration` import

A host may `@Import(EngineConfiguration.class)` itself (for example when it
builds `ScenarioEngine` through an application-owned factory with the full
constructor argument list) while `scenario-engine-starter` stays on the
classpath. Engine auto-configuration backs off in that case, but
`ScenarioDiagnosticsAutoConfiguration` still runs and registers the SLF4J and
optional Micrometer composite. Inject the same `ScenarioDiagnostics` bean into
your factory as the quickstart does. With only the core module and a manual
import, `NoOpScenarioDiagnostics` is registered as a Spring fallback bean.
Details: [Configuration — Diagnostics](configuration.md#diagnostics).

## Create the root scenario

Add `src/main/resources/scenarios/scenario-home.yaml`:

```yaml
id: home
start: ask-name

steps:
  ask-name:
    next: greeting
    body:
      - row:
          - text: "What is your name?"
    input:
      type: text
      target: user.name

  greeting:
    body:
      - row:
          - text:
              text: "Hello, {0}!"
              args:
                - ref: user.name
```

The default root id is `home`. To choose another id:

```properties
scenario.engine.root=onboarding
```

The complete YAML contract is in the
[Scenario DSL reference](scenario-dsl.md).

## Register the descriptor

Put the controller under the application's component-scan package:

```java
package com.example.scenario;

import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;

@ScenarioController(id = "home")
@ScenarioDescriptor("classpath:/scenarios/scenario-home.yaml")
public class HomeScenarioController {
}
```

The controller id and YAML `id` must match. The application fails during
bootstrap when the descriptor is missing, invalid, duplicated, or does not
match its controller.

See [Controllers](controllers.md) for actions, lifecycle hooks, choices, and
context patches.

## Provide a store and runtime factory

The starter deliberately does not create a `ScenarioStore` or a ready
`ScenarioEngine` bean. An engine is stateful for one `instanceId`, so the
application decides what constitutes a session.

```java
package com.example.scenario;

import online.digitilius.loom.engine.adapter.SimpleAdapterContext;
import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.ScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ScenarioEngineFactory {

    private static final int MAX_ENGINES = 1_000;

    private final ScenarioRegistry scenarios;
    private final ScenarioStore store;
    private final ScenarioTransitionAlgorithmFactory transitions;
    private final ChoiceOptionsResolver choices;
    private final InputParserRegistry parsers;
    private final InputValidatorRegistry validators;
    private final ScenarioDiagnostics diagnostics;
    private final Map<String, ScenarioEngine> engines =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<String, ScenarioEngine> eldest) {
                    return size() > MAX_ENGINES;
                }
            };

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            ScenarioDiagnostics diagnostics
    ) {
        this.scenarios = scenarios;
        this.store = store;
        this.transitions = transitions;
        this.choices = choices;
        this.parsers = parsers;
        this.validators = validators;
        this.diagnostics = diagnostics;
    }

    public synchronized ScenarioEngine forInstance(String instanceId) {
        return engines.computeIfAbsent(instanceId, id -> new ScenarioEngine(
                scenarios,
                store,
                transitions.create(),
                SimpleAdapterContext.of(id),
                choices,
                parsers,
                validators,
                diagnostics
        ));
    }

    public synchronized void release(String instanceId) {
        engines.remove(instanceId);
    }
}
```

The cache is bounded on purpose. An engine is one live session, so an
unbounded map of engines is a leak on a host that serves many conversations.
Dropping one is safe because the stack lives in the `ScenarioStore` and the
next engine for that id restores it; what must not happen is two live engines
for the same id, which is why access to the cache is serialized. Call
`release(...)` when a conversation ends, and release the matching
`ControlBinding` tokens with `ControlBinding.unbind(instanceId)` in the same
place. The [quickstart factory](../examples/quickstart/README.md#engine-eviction)
is this class with the eviction hook filled in.

Wire it with an application-owned store:

```java
@Configuration(proxyBeanMethods = false)
class ScenarioRuntimeConfiguration {

    @Bean
    ScenarioStore scenarioStore() {
        return new InMemoryScenarioStore();
    }

    @Bean
    ScenarioEngineFactory scenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            ScenarioDiagnostics diagnostics
    ) {
        return new ScenarioEngineFactory(
                scenarios, store, transitions, choices, parsers, validators, diagnostics);
    }
}
```

`InMemoryScenarioStore` is suitable for the single-process quickstart. Read
[Configuration](configuration.md) before selecting a production store or
concurrency model.

## Drive the engine

Push-based adapters dispatch an event and render the returned result:

```java
ScenarioEngine engine = factory.forInstance(instanceId);
EngineResult result = engine.dispatch(InputEvents.render());

if (result instanceof EngineResult.Render render) {
    ScreenView screen = ScreenView.compose(render.model(), null);
    host.paint(screen);
}
```

Map free text with `InputEvents.text(...)` and controls with
`InputEvents.from(...)`. Production bot, webhook, and UI integrations should
use this push loop. See [Adapter kit](adapter-kit.md).

## Run the example

The repository contains a standalone Spring Boot CLI application:

```bash
./gradlew -p examples/quickstart compileJava
./gradlew -p examples/quickstart bootRun
```

The example uses a composite build, so it does not require
`publishToMavenLocal`. It is not part of the root publication.

A larger host with CLI, Telegram, and Max adapters lives in
[examples/cafe](../examples/cafe/README.md) (composite build).

```bash
./gradlew -p examples/cafe bootRun
```
