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

# Cafe demo

Standalone Java 21 / Spring Boot 4.1.4 host for Loom Scenario Engine: one
YAML order flow, three adapters (CLI, Telegram, and Max).
The example is its own Gradle build and is not published with the engine.

Marketing write-up of the order flow, engine features, YAML excerpts, and
screenshot slots: [CASE.md](CASE.md).

## CLI

From the engine repository root (default profile `cli`):

```bash
./gradlew -p examples/cafe compileJava
./gradlew -p examples/cafe bootRun
```

Type a numbered control, free text on input steps, `#n` to press a button
while typing, or `quit`. Composite `includeBuild` substitutes the local
engine; `publishToMavenLocal` is not required.

## Telegram

```bash
TELEGRAM_BOT_TOKEN=... ./gradlew -p examples/cafe bootRun --args='--spring.profiles.active=telegram'
```

Long poll, one live message per chat, `/start` cancels back to home.
Webhook is out of scope.

## Max (VK messenger)

Long-polling mode via `scenario-engine-max-starter` (same cafe YAML and
controllers as CLI and Telegram).

```bash
MAX_BOT_TOKEN=... ./gradlew -p examples/cafe bootRun --args='--spring.profiles.active=max'
```

Profile `application-max.properties` sets `loom.max.enabled=true`,
`loom.max.mode=polling`, and `loom.max.token=${MAX_BOT_TOKEN:}`. The Max
adapter starts with the Spring context (`MaxAdapterLifecycle`); no separate
runner is required.

Optional TLS trust for the Max API (for example the Russian Ministry of
Digital Development root certificate) can be configured with:

- `loom.max.trust-store.path`
- `loom.max.trust-store.password`
- `loom.max.trust-store.type` (default `PKCS12`)
- `loom.max.trust-store.include-default` (default `true`)

Webhook mode (`loom.max.mode=webhook`) and ingress TLS are documented in
`scenario-engine-max-starter`; cafe defaults to polling for local runs.

## What it demonstrates

- Shared `ScenarioEngineFactory` and `InMemoryScenarioStore` per `instanceId`
  (`cli:local`, `tg:<chatId>`, `max:<chatId>`).
- Catalog choice, paginated items, details child, quantity, cart lines,
  checkout, `cancel` for a new order.
- Adapter-kit loop: `InputEvent` → `dispatch` → `HostEffects` → `ScreenView`.
- Telegram and Max callback tokens via `InMemoryControlBinding`; eviction
  unbinds them (Max also clears live-message state on LRU eviction).

## Composite build

```gradle
// examples/cafe/settings.gradle
includeBuild('../..')
```

Dependencies include `scenario-engine-starter` and
`scenario-engine-max-starter` from the included root build. The root
multi-project does not include this example, so run it with `-p examples/cafe`.
