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

# Loom и агенты

| | |
|--|--|
| Статус | Accepted |
| Дата | 2026-12-30 |
| Область | Направление A: агент пишет сценарии. Направление B: сценарий как инструмент агента через MCP |
| Норма YAML после фазы 0 | DSL 2.2: парсер, JSON Schema и [Scenario DSL reference](../scenario-dsl.md) принимают один и тот же YAML |

Этот документ фиксирует принятый дизайн. Он не описывает текущий движок и не является планом отдельных pull request. Реализация идёт по фазам в конце документа.

Два направления входят в один дизайн:

- **A.** Агент пишет сценарии Loom на DSL 2.2. Движок собирает все ошибки документа со стабильными кодами, путём и подсказкой. Отдельный tooling проверяет привязки к Java и делает ограниченный dry-run.
- **B.** Сценарий доступен агенту как инструмент MCP: текущий экран и только разрешённые действия. Состояние диалога несёт явный handle Loom, а не сессия транспорта.

---

## 1. Цели и не-цели

### 1.1 Направление A — агент пишет сценарии

**Цели**

- Сначала перевести движок на DSL 2.2: парсер, JSON Schema, [docs/scenario-dsl.md](../scenario-dsl.md) и примеры принимают один YAML. Агент пишет 2.2 напрямую.
- Дать узкий публичный фасад ядра, который собирает все ошибки документа: стабильный `code`, JSON Pointer, сообщение, подсказка.
- Оставить bootstrap fail-fast, но сообщать те же кодированные ошибки.
- Проверять привязки к Java и делать dry-run без запуска Spring Boot-приложения: CLI поверх фасада ядра.
- Переписать agent skill под 2.2 после миграции.
- Измерять first-try validity и сходимость fix-loop на 10–15 эталонных задачах без платных вызовов LLM в CI.

**Не-цели**

- Compatibility shims для DSL 2.1. После миграции 2.1 больше не принимается.
- Генерация Java-контроллеров как обязательная часть A.
- Полный previewer из [previewer-concept.md](../spec/previewer-concept.md): HTML, Mermaid, кликабельный сайт.
- Накопление ошибок внутри startup. Bootstrap по-прежнему не поднимает частично валидный набор.
- Вызов LLM из CI.
- Публикация `scenario-engine-validate` в релизе 0.2.0.

### 1.2 Направление B — сценарий как инструмент агента

**Цели**

- MCP-сервер на официальном Java MCP SDK показывает агенту текущий экран и только разрешённые действия и вводы.
- Сессия Loom (`instanceId`) — явный handle в аргументах tool.
- Изоляция сессий: один handle не читает и не двигает чужой стек.
- Сначала stdio. HTTP — позже, на servlet transport SDK, закрытый по умолчанию и с аутентификацией.
- Модули Loom не зависят от Spring AI.
- Граница движка сохраняется: адаптер говорит на `InputEvent`, `EngineResult` и `ScreenView`.

**Не-цели**

- LLM в ядре. Опциональный LLM-шаг — пример, не зависимость `scenario-engine`.
- Второй runtime для агентов.
- Сырой стек и session-ключи в ответе агенту по умолчанию.
- Зависимость модулей Loom от Spring AI и подъём пола Spring Boot ради неё.
- Публичный неаутентифицированный HTTP MCP endpoint.
- Публикация MCP-модулей в релизе 0.2.0.

### 1.3 Общие не-цели

- Релиз 0.2.0 до завершения миграции DSL 2.2 и диагностики ядра.
- Внутренние имена проектов в публичном репозитории.

---

## 2. Текущее состояние

Срез на дату принятия. Фаза 0 меняет YAML, схему, skill и диагностику; этот раздел фиксирует исходную точку.

### 2.1 Модули и поверхность

| Модуль | Роль | Источник |
|--------|------|----------|
| `scenario-engine` | Парсер, runtime, adapter kit | [architecture.md](../architecture.md) |
| `scenario-engine-starter` | Spring Boot auto-configuration | `scenario-engine-starter` |
| `scenario-engine-max`, `scenario-engine-max-starter` | Экспериментальный адаптер | [api-stability.md](../api-stability.md) |
| `examples/quickstart`, `examples/cafe` | Не публикуются | [README.md](../../README.md) |

Пакеты ядра: `online.digitilius.loom.engine.*`. `parse.ScenarioYamlLoader` стабилен и не требует Spring Boot ([api-stability.md](../api-stability.md)). Ядро уже зависит от `spring-context`. «Без Spring-приложения» означает без `ApplicationContext` и без Boot.

CI ([.github/workflows/ci.yml](../../.github/workflows/ci.yml)): `build`, `javadoc`, JaCoCo, `spotbugsMain`, сборка примеров. Пороги покрытия заданы у `:scenario-engine` и `:scenario-engine-max`.

Пол совместимости: Java 21, Spring Boot 4.1.4, Jackson 3.1.9 (`gradle/libs.versions.toml`, [api-stability.md](../api-stability.md)).

### 2.2 Что агент видит сейчас

**Skill расходится с кодом и со схемой.** [docs/spec/agent-skill/SKILL.md](../spec/agent-skill/SKILL.md) называет контракт DSL 2.1, ссылается на черновик 2.2 и держит блок Implementation status, который уже не совпадает с движком: render-time `load`, typed `commit` и отказ от `nextBy` / `clear` / `type: set` в коде есть. Skill одновременно учит целевой форме `visibleWhen` и пишет, что движок принимает другую форму. Проверка — одноразовый Python-скрипт против `docs/spec/scenario-dsl-2.2.schema.json`. Скрипт не входит в поставку и не знает Java-привязок.

**Публичный гайд и черновик расходятся.**

- [docs/scenario-dsl.md](../scenario-dsl.md) описывает реализованный DSL 2.1: среди прочего ещё принят `count: true`, а `visibleWhen` имеет форму `{ key, filled|empty }`.
- [docs/spec/scenario-dsl-2.2.md](../spec/scenario-dsl-2.2.md) — черновик цели. Часть блоков Implementation status и Appendix B отстаёт от кода: `ContextScope` уже содержит `STEP`, `SCENARIO`, `SESSION`, `OVERLAY`.
- [docs/spec/schema-notes.md](../spec/schema-notes.md): схема следует черновику 2.2. Движок схему не читает. В CI проверки схемы нет.
- [docs/spec/controller-api-2.1.md](../spec/controller-api-2.1.md) и [previewer-concept.md](../spec/previewer-concept.md) тоже опираются на устаревший baseline.

**Схема 2.2 и текущий парсер принимают разный YAML.**

| Конструкция | Схема 2.2 | Парсер сейчас |
|-------------|-----------|----------------|
| `visibleWhen: { filled: key }` | Принимает | Отвергает: нужен `key` (`VisibleWhenParser`) |
| `visibleWhen: { key, filled: true }` | Отвергает | Принимает |
| `visible` и `visibleWhen` вместе | Отвергает | Принимает |
| `action.count: true` | Не входит в допустимые ключи action | Принимает (`ScenarioActionParser`) |
| `details.globalTarget` | Отвергает | Принимает с warning (`ScenarioInputParser`) |

`examples/cafe/src/main/resources/scenarios/scenario-home.yaml` использует `count: true`. Пока парсер и схема расходятся, first-try агента измеряет это расхождение.

Skill не закрывает проверки, которые схема не выражает ([schema-notes.md](../spec/schema-notes.md) §3): ссылки шагов, фрагменты, уникальность row id, Java-имена. Без поднятого приложения у агента нет этого шага.

### 2.3 Валидация сейчас

- `ScenarioYamlLoader` останавливается на первой ошибке. `ScenarioParseException` несёт только текст и cause.
- Путь — dotted string внутри сообщения. Отдельных `code`, JSON Pointer и `hint` нет.
- DSL 2.2 §0.6 и Appendix A Q12 откладывали стабильные коды в RFC. Этот дизайн вводит их в ядре вместе с миграцией 2.2.
- Повтор ключей отвергается (`ScenarioYamlFactory`). Лимиты: 2 MiB, 50 aliases, 50 уровней вложенности.
- Проверки модели и привязок живут в bootstrap: `ScenarioModelValidator`, `ScenarioCallTargetValidator`, `ChoiceSourceValidator`, `ScenarioLoadValidator`, `ScenarioCommitValidator`, `ScenarioStepHandlerValidator`.
- Имя `invoke` без обработчика на bootstrap не проверяется: runtime отвечает `unknown action` (`ScenarioControllerDispatcher`).
- `ScenarioDirectoryLoader` помечен `@InternalApi`, требует префикс `scenario-*.yaml` и вызывает `requireRoot()`.

### 2.4 Runtime, на который опирается B

Граница канала уже есть ([adapter-kit.md](../adapter-kit.md)):

```text
InputEvent → ScenarioEngine.dispatch → EngineResult → ScreenView
```

- `InputEvent`: `Render`, `TextInput`, `CallbackInput`, `ChoiceInput`.
- `EngineResult`: `Render` или `Done`.
- `RenderModel`, `InputRender`, `InteractionMode` (`INPUT`, `COMMAND`, `CHOICE`) описывают экран.
- `ScreenView` и `ScreenKeyboard` собирают кнопки. `ScreenControl` — типизированное действие или выбор, без платформенных токенов.
- `instanceId` задаёт хост. `ScenarioStore` хранит стек по этому ключу. `LruEngineProvider` кэширует engine на `instanceId`.
- Starter не создаёт store, engine и `ScenarioAdapterContext` ([configuration.md](../configuration.md)).
- Пользовательские ошибки ввода сейчас пишутся в `error.message` (`ScenarioEngine`). Адаптер MCP читает фактический runtime.
- Сборка без Boot возможна вручную, как в `examples/cafe`.

Отдельного HTTP- или MCP-адаптера в репозитории нет. CLI есть только в примерах.

### 2.5 Previewer

[previewer-concept.md](../spec/previewer-concept.md): кода нет. Для dry-run агента нужны заглушки `invoke` / `commit` / `load` / `source`, иначе отсутствующий action даёт `unknown action`. Полный previewer в этот дизайн не входит.

### 2.6 MCP и целевой хост

- Официальный SDK: `io.modelcontextprotocol.sdk`, линия 2.x. Для Loom берутся `mcp-core` и `mcp-json-jackson3`. Spring WebMVC/WebFlux transports живут в Spring AI, не в SDK. HTTP этого дизайна идёт через servlet transport SDK.
- Spring AI в модули Loom не входит. Причина зафиксирована в ADR-10: целевой хост Jmix 3.1.x пинит Spring Boot 4.1.x, Jackson 3.2.3 и Spring AI 2.0.0; Spring AI 2.1 требует Boot 4.2.1.
- MCP revision 2026-07-28 убирает протокольную сессию и `Mcp-Session-Id`. Состояние между вызовами — явный handle в аргументах tool.
- Открытый HTTP MCP endpoint без аутентификации отдаёт все tools. Stdio сетевым не является.
- Проверка YAML идёт через SnakeYAML движка: схема требует YAML 1.1 ([schema-notes.md](../spec/schema-notes.md) §1).

---

## 3. Архитектура

### 3.1 Принцип

Ядро владеет разбором YAML, моделью и диагностикой документа. Агентский CLI, проверка привязок, dry-run и MCP — отдельные модули. Экспериментальные модули помечаются так же, как Max: они могут меняться в minor-релизах, хост пинит версию.

Релиз 0.2.0 содержит только миграцию DSL 2.2 и диагностику ядра. `scenario-engine-validate` и MCP-модули разрабатываются в репозитории и входят в CI, публикуются позже и остаются experimental.

### 3.2 Модули

```text
scenario-engine                         ядро; после фазы 0 — DSL 2.2 и диагностика
scenario-engine-starter                 существующий Boot starter

scenario-engine-validate                позже, experimental, не в 0.2.0
  CLI
  проверка привязок по BindingCatalog
  dry-run

scenario-engine-mcp                     позже, experimental, не в 0.2.0
  MCP tools поверх engine + adapter kit
  stdio
  реестр сессий
  mcp-core + mcp-json-jackson3

scenario-engine-mcp-starter             позже, experimental
  Boot auto-configuration
  HTTP на servlet transport SDK
  закрыт по умолчанию, с аутентификацией
  без Spring AI

examples/agent-authoring                не публикуется
examples/mcp-host                       не публикуется
examples/llm-step                       не публикуется, опционально
```

Отдельный Gradle plugin в принятый объём не входит. Потребитель вызывает CLI или фасад ядра.

### 3.3 Пакеты

```text
online.digitilius.loom.engine.parse
  ScenarioDocuments          публичный фасад: validate документа и набора

online.digitilius.loom.validate
  ValidateCli
  BindingCatalog
  DryRun

online.digitilius.loom.mcp
  LoomMcpServer
  LoomMcpTools
  LoomSessionRegistry
  AgentScreen

online.digitilius.loom.mcp.starter
  LoomMcpAutoConfiguration
  LoomMcpProperties
```

Фасад живёт в ядре, в существующем пакете разбора. Имя `ScenarioDocuments` — принятое имя фасада; соседние типы диагностики (`ValidationReport`, `ValidationIssue`) принадлежат тому же фасаду. Текущий `ScenarioYamlLoader.load` остаётся fail-fast для хостов, которым нужен `ScenarioDefinition`.

### 3.4 Зависимости

```text
scenario-engine-validate  → scenario-engine

scenario-engine-mcp       → scenario-engine
                          → io.modelcontextprotocol.sdk:mcp-core
                          → io.modelcontextprotocol.sdk:mcp-json-jackson3

scenario-engine-mcp-starter → scenario-engine-mcp
                            → scenario-engine-starter
                            → servlet API / spring-boot-starter-webmvc только для HTTP
                            → без org.springframework.ai

examples/*                → composite build
```

Ядро не зависит от validate, MCP, Spring AI и отдельного schema-validator как runtime-зависимости агента. JSON Schema остаётся спецификацией и проверкой CI: после фазы 0 она принимает ровно тот YAML, что и парсер.

Версии SDK и Jackson 3.2.x фиксируются в `gradle/libs.versions.toml` только после пробной сборки. Пол Jackson опубликованных артефактов 0.2.0 остаётся тем, который задаёт релиз; совместимость MCP с Jackson 3.2.x проверяет отдельный прогон CI, не поднимая пол без отдельного решения.

### 3.5 Что остаётся в ядре

- Парсер DSL 2.2, модель, runtime, adapter kit, store SPI.
- Сбор всех ошибок документа, стабильные коды, JSON Pointer, подсказка.
- Публичный фасад `ScenarioDocuments.validate`.
- Fail-fast `ScenarioYamlLoader.load`.
- Bootstrap и hot deploy: по-прежнему останавливаются, но текст отказа несёт код, путь и подсказку.

### 3.6 Что experimental

| Артефакт | Почему |
|----------|--------|
| `scenario-engine-validate` | Новый CLI и dry-run; публикуется после 0.2.0 |
| `scenario-engine-mcp`, `scenario-engine-mcp-starter` | Протокол MCP и модель handle; публикуются после 0.2.0 |
| Dry-run | Заглушки обработчиков, без полного previewer |
| LLM-step example | Не продукт ядра |

Диагностика документа после фазы 0 — часть ядра, не experimental tooling.

---

## 4. Ключевые контракты

### 4.1 Модель ошибки документа

Фасад возвращает один отчёт. Успех — `ok: true` и отсутствие `error`.

```json
{
  "ok": false,
  "dsl": "2.2",
  "issues": [
    {
      "code": "YAML_UNKNOWN_FIELD",
      "severity": "error",
      "source": "scenarios/scenario-home.yaml",
      "pointer": "/steps/welcome/actions/0/row/1/button/action/count",
      "message": "unknown field: count",
      "hint": "Remove count. A counter belongs in a load overlay and button args."
    }
  ]
}
```

| Поле | Смысл |
|------|--------|
| `code` | Стабильный идентификатор. Не локализуется |
| `severity` | `error` или `warning` |
| `source` | Метка документа, как у `ScenarioYamlLoader` |
| `pointer` | JSON Pointer (RFC 6901). Пустая строка — корень документа |
| `message` | Текст для человека и агента |
| `hint` | Что сделать. Без синтаксиса, которого нет в DSL 2.2 |

Правила:

- Фасад собирает все ошибки, которые можно найти без исполнения сценария.
- Порядок: `source`, затем `pointer`, затем `code`.
- `warning` не делает `ok: false`, если нет ни одного `error`.
- Bootstrap и hot deploy остаются fail-fast: они не публикуют набор, но отказ называет тот же `code`, `pointer` и `hint`.
- `ScenarioYamlLoader.load` может по-прежнему бросать исключение на первой ошибке. Полный список даёт фасад.

Черновой каталог кодов. Полный перечень закрывается в фазе 0 вместе с миграцией, до релиза 0.2.0:

| Code | Когда |
|------|--------|
| `YAML_SYNTAX` | SnakeYAML не разобрал документ |
| `YAML_DUPLICATE_KEY` | Повтор ключа |
| `YAML_LIMIT` | 2 MiB / aliases / nesting |
| `YAML_ROOT` | Корень не mapping |
| `YAML_UNKNOWN_FIELD` | Закрытый mapping |
| `YAML_TYPE` | Неверный YAML-тип |
| `YAML_REQUIRED` | Нет обязательного ключа |
| `REF_START` | `start` не из `steps` |
| `REF_STEP` | `next` / `goto` в неизвестный шаг |
| `REF_SCENARIO` | `call` / `scenario` / `details` на незарегистрированный id |
| `REF_FRAGMENT` | Фрагмент, params, arguments |
| `ROW_ID_DUPLICATE` | Повтор row id |
| `ROW_SHAPE` | Placement, alone-in-row, toast/poll limits |
| `BIND_CONTROLLER` | id контроллера не равен id сценария |
| `BIND_LOAD` | `load` без метода |
| `BIND_COMMIT` | `commit` без action или неверная сигнатура |
| `BIND_SOURCE` | provider / enum / options |
| `BIND_INVOKE_UNDECLARED` | `invoke` без обработчика; warning проверки привязок |

Коды `BIND_*`, которым нужны Java-классы или каталог, фасад документа не выдумывает. Их добавляет `scenario-engine-validate`, когда каталог передан. Bootstrap продолжает проверять живые контроллеры и сообщает те же коды.

### 4.2 Уровни проверки

```text
L0  YAML: синтаксис, дубликаты, лимиты                  ядро
L1  Документ: форма, закрытые ключи, локальные ссылки   ядро
L2  Набор документов: call/details, фрагменты, root     ядро
L3  Привязки: BindingCatalog или живые контроллеры      validate / bootstrap
L4  Dry-run: граф и обход с заглушками                  validate
```

L0–L2 не требуют Java-классов приложения и доступны через `ScenarioDocuments.validate` без Boot.

`BindingCatalog` — явный файл:

```yaml
scenarios:
  home:
    actions: [restart]
    loads: []
    sources: []
```

Без каталога L3 в CLI не запускается, и отчёт говорит `bindings: skipped`.

### 4.3 Фасад ядра

```java
public final class ScenarioDocuments {
    public static ValidationReport validate(Path scenario, Path fragments);
    public static ValidationReport validate(List<Path> scenarios, Path fragments);
}
```

Фасад не стартует Spring и не исполняет контроллеры. Параллельные вызовы не делят один loader: текущий `ScenarioYamlLoader` не потокобезопасен.

`load` остаётся способом получить `ScenarioDefinition`. Валидатор агента вызывает фасад, а не разбирает текст `ScenarioParseException`.

### 4.4 CLI

`scenario-engine-validate` — тонкая обёртка.

```text
loom-validate --scenarios DIR [--fragments DIR] [--bindings FILE]
              [--level document|set|bindings]
              [--format json|text]
              [--dry-run]
```

- JSON — формат агента. Text повторяет те же поля.
- Exit code: `0` нет `error`, `1` есть `error`, `2` ошибка запуска.
- CLI вызывает фасад ядра для L0–L2 и не содержит второй парсер.
- Отдельный Gradle plugin не входит в принятый объём.

### 4.5 Dry-run

Не previewer. Старт с `start` или с указанного шага.

- Статический граф: достижимые и недостижимые шаги по `goto`, `next`, `call`, `scenario`, `details`, `exit`, `cancel`.
- `invoke` и `commit` — рёбра «решает обработчик».
- Обход через `ScenarioEngine.dispatch` только с заглушками и необязательными фикстурами.
- Лимит глубины и отчёт об обрезке.

Без фикстур dry-run не вызывает отсутствующий action. Заглушки регистрируются только внутри validate-модуля. Если для этого нужны типы `@InternalApi`, это записывается в [api-stability.md](../api-stability.md) при появлении модуля.

### 4.6 Benchmark направления A

Место: `examples/agent-authoring/`. Не публикуется и не входит в `check` ядра.

- `tasks/*.md` — 10–15 формулировок.
- `expected/` — свойства: обязательные шаги, типы input, запрещённые ключи, имена `invoke` / `load` / `source`.
- `golden/` — валидные документы DSL 2.2 для CI.
- Harness читает каталог YAML, вызывает фасад и CLI, пишет `firstTryOk`, `issueCodes`, `fixIterations`, `converged`.

CI проверяет `golden/`, негативные фикстуры с ожидаемыми кодами и harness на записанных ответах. Живой прогон агента — отдельная команда, только с явным флагом. В CI его нет. Порог «агент достаточно хорош» в CI не ставится.

Skill переписывается под DSL 2.2 в той же фазе, что и validate: один принимаемый YAML, проверка через фасад или CLI, без Python-скрипта как контракта.

### 4.7 MCP: набор tools

Каждый tool, который трогает диалог, принимает `sessionId`.

**`loom_list_scenarios`**  
Вход: `{}`. Выход: список `{ id, start }` и `root`.

**`loom_start_session`**  
Вход: `{ "scenarioId": "home", "locale": "en", "seed": { "session": {} } }`.  
`scenarioId` по умолчанию — root. `seed.session` принимает только ключи allowlist хоста.  
Выход: `{ "sessionId": "…", "screen": { … } }`.  
`sessionId` непрозрачный, с высокой энтропией, и является Loom `instanceId` с префиксом канала, например `mcp:<random>`.

**`loom_get_state`**  
Вход: `{ "sessionId": "…" }`. Выход: текущий `screen` без изменяющего dispatch. Нет стека — `SESSION_NOT_FOUND`.

**`loom_submit`**  
Ровно одно из: `actionId`, `choice.value`, `text`, `page`.  
Агент не присылает сырой `ScenarioAction` и не называет произвольный шаг. Сервер проверяет, что действие есть на текущем экране этой сессии, затем вызывает `InputEvents`.  
Если `mode` не `INPUT`, текст отвергается до dispatch: `ACTION_NOT_ALLOWED`.  
Выход: новый `screen` либо `{ "done": true }`.

**`loom_get_history`**  
Вход: `{ "sessionId": "…", "limit": 20 }`. Краткие записи экрана и отправленного действия. Без session context.

**`loom_end_session`**  
Удаляет стек, освобождает engine и binding. Повтор безопасен.

Отдельный tool для `cancel` не нужен, если cancel уже кнопка сценария.

### 4.8 Форма `screen`

```json
{
  "sessionId": "mcp:…",
  "scenarioId": "catalog",
  "stepId": "list",
  "done": false,
  "mode": "CHOICE",
  "text": "…",
  "prompt": "…",
  "input": {
    "type": "choice",
    "options": [ { "value": "2", "label": "Espresso" } ]
  },
  "actions": [
    { "id": "a1", "label": "Back", "kind": "exit" }
  ],
  "notices": [
    { "kind": "error", "text": "Invalid input" }
  ]
}
```

- `actions[].id` действителен только для этого экрана этой сессии.
- `choice.value` должен быть среди текущих options.
- Текст разрешён через `ScenarioMessageResolver` хоста.
- `notices` собираются из фактического runtime, включая `error.message`, пока движок его пишет.
- `scenarioId` и `stepId` агенту видны. Context — только allowlist хоста, пустой по умолчанию.
- `outputSchema` tool — JSON Schema 2020-12, корень `object`.

### 4.9 Сессии

| Понятие | Смысл |
|---------|--------|
| MCP connection | Транспорт. В 2026-07-28 не является сессией приложения |
| `sessionId` | Handle Loom-диалога, равный `instanceId` |
| Principal | Кто аутентифицирован на HTTP. Handle принадлежит principal |

- `loom_start_session` создаёт `instanceId`, кладёт engine в `LruEngineProvider`, делает первый `dispatch(Render)`.
- Вызовы одного `sessionId` не идут параллельно.
- Чужой или неизвестный handle даёт `SESSION_NOT_FOUND`, без различия «нет» и «не ваш».
- Idle timeout и потолок числа сессий задаёт хост.
- Stdio: один процесс, один локальный principal. Handle всё равно обязателен.
- `Mcp-Session-Id` клиента старой revision не выбирает Loom-стек.
- История живёт в памяти адаптера и не является `ScenarioStore`.
- Store и engine factory создаёт хост, как у текущего starter. In-memory store допустим только в example.

Сервер говорит на той revision, которую согласует выбранный SDK, и в любом случае требует `sessionId` в аргументах.

### 4.10 Транспорт

| Транспорт | Где | Когда |
|-----------|-----|--------|
| stdio | `scenario-engine-mcp` | Первая поставка MCP |
| Streamable HTTP | `scenario-engine-mcp-starter` | Позже, servlet transport SDK |

SSE не выбирается. Spring AI transport не используется.

### 4.11 Безопасность и изоляция

- Stdio не слушает порт.
- HTTP выключен, пока хост явно не включил MCP и не задал аутентификацию. Анонимный `/mcp` не открывается.
- На HTTP проверяется `Origin`.
- Principal видит только свои `sessionId`.
- `seed` и allowlist не принимают `__ui.*` и не пишут в чужой instance.
- Размер `text`, число options и длина history ограничены.
- Контроллеры исполняются с правами процесса. MCP не добавляет sandbox.
- Логи не пишут session context целиком.

### 4.12 Совместимость Jackson для MCP

Модули MCP собираются на Jackson проекта и дополнительно прогоняются в CI на Jackson 3.2.x. Прогон проверяет, что `mcp-json-jackson3` и tools MCP работают на линии, которую пинит Jmix 3.1.x (Jackson 3.2.3). Прогон не меняет опубликованный пол 0.2.0 сам по себе.

### 4.13 Опциональный LLM-шаг

Не SPI ядра. Пример: контроллер вызывает модель из `@Action` или `@OnStepEnter` и сам возвращает `ControllerResult`. Если позже понадобится общая точка, она живёт вне `scenario-engine`:

```java
public interface LlmStep {
    LlmStepResult complete(LlmStepRequest request);
}

public record LlmStepRequest(
        String scenarioId,
        String stepId,
        String instruction,
        Map<String, String> inputs
) {}

public record LlmStepResult(
        String text,
        Map<String, String> fields
) {}
```

---

## 5. Решения (ADR)

### ADR-1. Сначала DSL 2.2, агент пишет 2.2

**Решение.** Фаза 0 переводит парсер, JSON Schema, [docs/scenario-dsl.md](../scenario-dsl.md) и примеры на DSL 2.2. Парсер и схема принимают один и тот же YAML. Агент пишет 2.2 напрямую. Shim для 2.1 нет. Skill переписывается под 2.2 после миграции.

**Альтернативы.** Учить агента текущему 2.1. Принимать оба диалекта. Отдать агенту схему 2.2 до миграции парсера.

**Почему.** Иначе first-try измеряет расхождение документов. Два диалекта — compatibility shim, который этот дизайн не делает.

### ADR-2. Диагностика документа живёт в ядре

**Решение.** Сбор всех ошибок, стабильные коды, JSON Pointer и подсказка входят в ядро вместе с миграцией 2.2. Публичный вход — узкий фасад `ScenarioDocuments.validate`. `scenario-engine-validate` — тонкая обёртка: CLI, привязки, dry-run.

**Альтернативы.** Отдельный модуль со своим разбором. Только CLI без фасада. Оставить агенту текст `ScenarioParseException`.

**Почему.** Коды и пути нужны bootstrap, hot deploy, CLI и агенту из одного места. Второй парсер снова разъедется со схемой.

### ADR-3. Парсер и схема принимают один YAML

**Решение.** После фазы 0 JSON Schema и парсер принимают ровно один набор документов DSL 2.2. Расхождение — дефект репозитория, его ловит CI. Агенту не отдаётся схема, которую парсер не принимает.

**Альтернативы.** Схема как единственный валидатор. Парсер без схемы. Схема 2.2 при парсере 2.1.

**Почему.** [schema-notes.md](../spec/schema-notes.md) уже требует совпадения нормы и схемы. Для агента схема полезна как описание формы; авторитет приёмки — парсер и фасад, и они совпадают со схемой.

### ADR-4. Фасад собирает все ошибки, bootstrap остаётся fail-fast

**Решение.** `ScenarioDocuments.validate` возвращает полный список. Bootstrap и hot deploy не публикуют набор при первой же ошибке, но отказ содержит код, pointer и hint. `load` может остаться fail-fast.

**Альтернативы.** Накопление ошибок внутри startup. Одна ошибка и для агента.

**Почему.** Fix-loop агента нужен список. Хост при старте по-прежнему не поднимает частично валидный набор ([architecture.md](../architecture.md)).

### ADR-5. Привязки — явный каталог

**Решение.** CLI проверяет L3 по `BindingCatalog` или по явно переданному набору классов. Без этого уровень пропускается. Bootstrap по-прежнему проверяет живые контроллеры.

**Альтернативы.** Всегда сканировать classpath. Не проверять Java.

**Почему.** Имена `invoke` / `load` / `source` схема не видит. Сканирование чужого classpath без модели хоста даёт ложные отказы.

### ADR-6. Dry-run не ждёт полный previewer

**Решение.** Validate даёт статический граф и ограниченный обход с заглушками. HTML и кликабельный сайт не входят.

**Альтернативы.** Сначала весь previewer. Не делать dry-run.

**Почему.** Агенту нужен ответ «шаг недостижим», не макет канала.

### ADR-7. Benchmark в examples, без LLM в CI

**Решение.** `examples/agent-authoring`, записанные ответы в CI, живой агент только вручную.

**Альтернативы.** Модуль в корневом `check`. CI с ключом модели.

**Почему.** Корневая сборка не зависит от модели и сети.

### ADR-8. MCP — ещё один адаптер

**Решение.** `scenario-engine-mcp` переводит tools в `InputEvent` и собирает `screen` из `EngineResult` и `ScreenView`.

**Альтернативы.** Отдельный runtime. Сырой `dispatch` в одном tool.

**Почему.** Сырой dispatch позволяет агенту уйти со сценария. Смысл направления B — только разрешённые действия.

### ADR-9. Handle в аргументах

**Решение.** `sessionId` обязателен для tools состояния. Транспортная сессия MCP не является сессией Loom.

**Альтернативы.** Один диалог на stdio-процесс. Привязка к `Mcp-Session-Id`.

**Почему.** Ревизия 2026-07-28 требует явный handle. Контракт одинаков для stdio и HTTP.

### ADR-10. Официальный MCP SDK, без Spring AI

**Решение.** Модули Loom зависят от `io.modelcontextprotocol.sdk:mcp-core` и `mcp-json-jackson3`. Spring AI в модули Loom не входит. HTTP позже строится на servlet transport SDK. Отдельный CI-прогон проверяет MCP на Jackson 3.2.x.

**Альтернативы.** Spring AI starter. Свой JSON-RPC. Поднять Spring Boot до 4.2.1 ради Spring AI 2.1.

**Почему.** Jmix 3.1.x — ключевой целевой хост — пинит в BOM Spring Boot 4.1.x, Jackson 3.2.3 и Spring AI 2.0.0. Spring AI 2.1 требует Boot 4.2.1. Зависимость Loom от Spring AI связала бы MCP с чужим полом Boot и с линией Spring AI, которую этот хост не поднимает. Официальный SDK даёт stdio и servlet HTTP и сериализует JSON через Jackson 3.

### ADR-11. HTTP MCP закрыт по умолчанию

**Решение.** Stdio можно включить без сети. HTTP не стартует без явного флага и аутентификации хоста.

**Альтернативы.** Открытый endpoint, безопасность целиком на хосте. Только stdio без последующего HTTP.

**Почему.** Открытый `/mcp` отдаёт все tools без credentials, в том числе на localhost.

### ADR-12. Агент не видит session context по умолчанию

**Решение.** `screen` содержит текст, prompt, options, actions, `scenarioId` и `stepId`. Context — только allowlist хоста, пустой по умолчанию.

**Альтернативы.** Отдавать весь стек. Скрыть и идентификаторы шага.

**Почему.** Для процедуры достаточно экрана и разрешённых действий. `scenarioId` и `stepId` не являются секретами сессии.

### ADR-13. LLM внутри шага — пример

**Решение.** Пример в `examples/llm-step`, фаза 4. Ядро не получает клиент модели.

**Альтернативы.** SPI в ядре. Запретить вызов модели из контроллера.

**Почему.** Контроллер уже может вызвать сервис. Решение о переходе остаётся в `ControllerResult`.

### ADR-14. Skill переписывается после миграции 2.2

**Решение.** После фазы 0 skill описывает только DSL 2.2 и проверку через фасад или CLI. Смеси CURRENT/TARGET внутри правил нет.

**Альтернативы.** Оставить skill картой будущего. Держать два skill.

**Почему.** Агент должен видеть тот YAML, который движок принимает.

### ADR-15. Релиз 0.2.0 ждёт миграцию 2.2

**Решение.** Первая публичная 0.2.0 выходит после DSL 2.2 и диагностики ядра. В 0.2.0 нет `scenario-engine-validate` и MCP-модулей. Они живут в репозитории и в CI, публикуются позже как experimental.

**Альтернативы.** Выпустить 0.2.0 на DSL 2.1. Включить validate и MCP в 0.2.0.

**Почему.** Публичный контракт YAML не должен смениться сразу после первой публикации. Tooling и MCP опираются на уже принятый 2.2 и кодированную диагностику.

---

## 6. Решения по вопросам

Вопросы черновика закрыты. Где решение владельца отличается от рекомендации черновика, действует решение владельца.

1. **Какой YAML агент сдаёт?**  
   DSL 2.2. Движок сначала мигрирует: парсер, JSON Schema, [docs/scenario-dsl.md](../scenario-dsl.md) и примеры. Shim для 2.1 нет.

2. **Закрывать ли расхождения до tooling?**  
   Да. Миграция 2.2 — фаза 0 и условие релиза 0.2.0. Validate и MCP идут после неё.

3. **Публиковать ли validate сразу?**  
   Нет. Модуль разрабатывается в репозитории и в CI, публикуется позже, experimental. То же для MCP.

4. **Где живут стабильные коды?**  
   В ядре. Фасад возвращает `code`, JSON Pointer, сообщение и hint. Bootstrap fail-fast, но сообщает те же кодированные ошибки.

5. **Нужен ли Gradle plugin?**  
   Нет в принятом объёме. Достаточно фасада ядра и CLI.

6. **`invoke` без обработчика?**  
   Warning проверки привязок. Bootstrap это не отвергает.

7. **Dry-run в validate?**  
   Статический граф — да. Обход через engine с заглушками — сразу после графа. HTML previewer не входит.

8. **Где эталонные задачи?**  
   `examples/agent-authoring`.

9. **Какая revision MCP обязательна?**  
   Та, которую согласует выбранный SDK. `sessionId` в аргументах обязателен в любом случае.

10. **Какой MCP SDK?**  
    Официальный `mcp-core` + `mcp-json-jackson3`. Без Spring AI. Причина — ADR-10.

11. **HTTP в первой поставке MCP?**  
    Нет. Сначала stdio. HTTP — следующая фаза, servlet transport SDK, закрыт по умолчанию, с аутентификацией.

12. **Кто создаёт store и engine factory?**  
    Хост, как у текущего starter. In-memory store — только в example.

13. **Показывать ли `scenarioId` и `stepId`?**  
    Да. Context — нет, кроме allowlist.

14. **Текст при mode не `INPUT`?**  
    Отказ `ACTION_NOT_ALLOWED` до dispatch.

15. **Пример LLM-step?**  
    Да, фаза 4, без нового модуля ядра и без зависимости ядра.

16. **Experimental?**  
    Validate и MCP — experimental и не входят в 0.2.0. Диагностика документа после фазы 0 — часть ядра.

17. **Публичный фасад в ядре?**  
    Да. `ScenarioDocuments.validate`. Validate не копирует парсер.

Дополнительно принято:

- Релиз 0.2.0 удерживается до миграции DSL 2.2 и диагностики ядра.
- CI получает прогон совместимости MCP на Jackson 3.2.x.

---

## 7. Фазы

**Phase 0 — DSL 2.2 и диагностика ядра, затем 0.2.0.** Парсер, JSON Schema, [docs/scenario-dsl.md](../scenario-dsl.md) и примеры принимают один YAML 2.2, без shim для 2.1. Ядро собирает все ошибки документа со стабильными кодами, JSON Pointer и подсказкой через `ScenarioDocuments.validate`. Bootstrap остаётся fail-fast и сообщает кодированные ошибки. Релиз 0.2.0 выходит только после этой фазы и содержит её результат, без validate и без MCP.

**Phase 1 — validate, skill, benchmark.** `scenario-engine-validate` даёт CLI, проверку `BindingCatalog` и dry-run поверх фасада ядра. Agent skill переписывается под 2.2. Benchmark живёт в `examples/agent-authoring`; CI гоняет golden-документы и записанные ответы, без LLM. Модуль в CI, публикация позже, experimental.

**Phase 2 — MCP stdio.** `scenario-engine-mcp` на `mcp-core` и `mcp-json-jackson3`, без Spring AI. Tools, handle-сессии, экран из `ScreenView`. Пример — `examples/mcp-host`. CI включает прогон на Jackson 3.2.x. Модуль experimental, публикация позже.

**Phase 3 — MCP HTTP starter.** `scenario-engine-mcp-starter` поднимает servlet transport SDK. Endpoint закрыт по умолчанию, с аутентификацией и проверкой `Origin`.

**Phase 4 — пример LLM-step.** `examples/llm-step`: контроллер вызывает модель, переход остаётся решением `ControllerResult`. Ядро не получает зависимость на LLM.

Каждый новый модуль проходит те же ворота, что и текущие: JUnit 6, SpotBugs, Javadoc `-Werror`. Пороги JaCoCo для новых модулей задаются отдельно и не ослабляют пороги ядра.
