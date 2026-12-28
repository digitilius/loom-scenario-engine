# Loom Scenario Previewer — концепция

Статус: концепт, кода нет. Нормативный YAML — черновик [`scenario-dsl-2.2.md`](scenario-dsl-2.2.md), Java-контракт — [`controller-api-2.1.md`](controller-api-2.1.md). Факты о движке сверены с исходниками ветки `telegram-message-formatting` (7c6906c).

## 1. Цель и аудитория

Показать экраны и переходы сценария **до того, как написан Java-код**: только YAML, сообщения и файл с тестовыми данными.

| Аудитория | Что нужно |
|-----------|-----------|
| Клиент (демо, согласование) | Ссылка или zip: «вот так будет выглядеть бот», можно покликать |
| Документация, статьи | Стабильные картинки экранов и граф переходов, встраиваемые в Markdown |
| Ревью YAML | Диф «до/после» в виде экранов; видно битые ссылки и недостижимые шаги |
| Разработчик контроллеров | Карта того, какие `invoke`/`commit`/`load`/`source` придётся реализовать |

Не цель: эмулировать бизнес-логику, проверять контроллеры, заменять тесты.

## 2. Что показывает

**Граф переходов** (Mermaid-исходник и SVG), по одному на сценарий плюс сводный граф вызовов между сценариями:

| Ребро | Источник в YAML | Вид |
|-------|-----------------|-----|
| `goto`, `next` | Кнопка, шаг | Сплошное |
| `type: scenario` / `call` | Кнопка, шаг | Сплошное в другой сценарий (кластер) |
| `exit`, `cancel` | Кнопка | В псевдоузел «назад / корень» |
| `invoke`, `commit` | Кнопка, `input.commit` | Пунктир «решает обработчик» + исходы из фикстур (§3.3) |
| `details` | `input.details` | Сплошное в дочерний сценарий |
| `load`, `source`, `count` | Шаг, ввод, кнопка | Не рёбра, а пометки на узле (Java-привязки) |

**Экран шага** — макет в стиле Telegram: тело (text, message, field, markdown, quote, pre, separator, изображение шапки), подсказка ввода, inline-клавиатура (варианты выбора, пагинация, ряды действий), toast-слот. Неактивные кнопки показаны серыми.

**Навигация кликом**: кнопка ведёт на следующий экран; для `invoke`/`commit` показывается выбор исхода («решает обработчик»).

## 3. Рендер без Java

### 3.1 Файл фикстур

Рядом со сценарием лежит `<id>.preview.yaml`. Он подменяет всё, что в проекте даёт Java: контекст, оверлеи `load`, варианты выбора, счётчики, исходы обработчиков.

```yaml
scenario: wishes
locale: ru
messages: [ i18n/messages_ru.properties ]   # без них показываются ключи
global: { user.name: "Анна", list.pageSize: 5 }
steps:
  list:
    local: { wish.id: "" }
    load: { wishes.viewHeader: "Мои желания", wishes.claimable.count: 3 }   # оверлей load
    choices:
      actor-wishes:
        - { value: "1", text: "Велосипед" }
        - { value: "2", text: "Книга" }
    counts: { cart-open: 2 }                  # то, что дал бы Countable
actions:
  wishes-view:
    outcomes:
      - { label: "Вкладка «Можно взять»", result: stay, global: { wishes.viewMode: claimable } }
      - { label: "Вкладка «История»",      result: stay, global: { wishes.viewMode: history } }
  apply-preset:                               # commit-обработчик
    outcomes:
      - { label: "WEEKLY", result: goto, step: weekly-pattern }
      - { label: "DAILY",  result: goto, step: start-time }
      - { label: "Ошибка", result: fail, message: "Шаблон недоступен" }
variants:                                     # именованные состояния для документации
  list.empty: { step: list, choices: { actor-wishes: [] } }
```

Правила:
- Без фикстуры шаг всё равно рендерится: пустой контекст, пустые списки (`emptyState`), ключи сообщений вместо текстов.
- Фикстура проверяется своей JSON Schema; ключи, которых нет в сценарии (`steps`, `actions`, `source`), — предупреждение.
- `result` повторяет виды `ControllerResult`: `stay | goto | call | complete | exit | fail`, плюс `global`/`local` как патчи.

### 3.2 Видимость

`visibleWhen: { filled | empty: k }`, `hideWhenEmpty` и переопределения `__ui.visible.<id>` вычисляются по контексту из фикстуры. Значимые альтернативы задаются через `variants` (например, «задача активна / на паузе»), и в документации рендерятся оба экрана.

### 3.3 Неразрешённые переходы

`invoke`, `commit` и навигация из `@OnStepEnter` в YAML не видны. Превьюер:
- в графе рисует пунктирное ребро «решает обработчик» с подписями исходов из `outcomes`;
- в кликабельном режиме показывает выбор исхода; при одном исходе применяет его сразу;
- без `outcomes` выполняет `stay()` и помечает кнопку «нет фикстуры»;
- исход `fail` показывает error-toast с `message` (целевое поведение 2.1, spec §5.10).

## 4. Переиспользование движка (по исходникам)

| Компонент | Где | Можно ли использовать | Основание |
|-----------|-----|-----------------------|-----------|
| JSON Schema 2.2 | `docs/spec/scenario-dsl-2.2.schema.json` | Да, предпроверка YAML и автодополнение | — |
| Парсер YAML + фрагменты | `parse.ScenarioDirectoryLoader.loadInto(registry, dir, fragmentsDir)`, `ScenarioYamlLoader` | Да, без Spring | Публичные классы ядра |
| Рендер в модель экрана | `ScenarioEngine.dispatch(InputEvent)` → `EngineResult` → `adapter.ScreenView.compose(model, …)` | Да, это единственный путь | `RenderModelBuilder` package-private, отдельно не вызывается |
| Канально-нейтральный экран | `ScreenView` (body-сегменты, prompt, keyboard, mode, image, poll), `ScreenKeyboard`, `ScreenButton`/`ScreenControl` | Да, источник для HTML-макета | `docs/adapter-kit.md`, «Screen view» |
| Telegram-рендер | Только `examples/cafe/.../telegram/TelegramScreens` (ScreenView → text + entities + inline keyboard) | Как образец; в ядре Telegram-адаптера нет | Модули: `scenario-engine`, `scenario-engine-starter` |
| CLI-адаптер | Только примеры: `examples/{quickstart,cafe}/.../CliScenarioRunner` | Как образец цикла dispatch → `ScreenView.compose(model, null)` | Не опубликован |
| Хранилище | `store.InMemoryScenarioStore`; `model.ScenarioStack` и `ScenarioInstance` публичные | Да: стек с контекстом из фикстуры кладётся в store до dispatch | Движок восстанавливает стек из store |
| Сообщения | `adapter.PassthroughMessageResolver` | Да: ключи вместо текстов, если нет `messages` | — |

**Работает ли движок без контроллеров.** Да, с оговорками (`ScenarioControllerDispatcher`, `ScenarioTransitionAlgorithm`):
- отсутствующий `@OnStepEnter`/`@OnStepExit` даёт `stay()`, рендер идёт;
- отсутствующее действие даёт `fail("unknown action: <name>")`, то есть в базовой версии пишется `error.message`. Превьюер должен перехватывать такие действия до движка или регистрировать заглушки;
- отсутствующий загрузчик вызывает (`ScenarioLoadRegistry`, публичный `register(name, ScenarioLoadMethod)`) `IllegalStateException` «Unknown load» внутри `applyStepLoad`; в базовой версии это `error.message` и пропуск enter-хука. Нужны загрузчики-заглушки из фикстур;
- отсутствующий `ChoiceProvider` — `ScenarioRuntimeException`; нужны провайдеры из фикстур (`ChoiceProviderRegistry`).

Сборка без Spring возможна вручную, как в `examples/quickstart/ScenarioEngineFactory`: `ScenarioRegistry`, `ScenarioTransitionAlgorithmFactory(registry, navigationExecutor, dispatcher, loadRegistry)`, `ChoiceOptionsResolver`, парсеры и валидаторы ввода, `Countable`. Заглушки обработчиков регистрируются через `ScenarioHandlerRegistry.registerAction(scenarioId, name, new ScenarioHandlerMethod(stub, method))`: один метод-заглушка на все имена, исход выбирается по `ActionInvocation.name()`. Это `@InternalApi`, поэтому превьюер — часть репозитория движка и версионируется вместе с ним.

**Ограничение базовой версии.** `VisibleWhenParser` требует `key` и ровно один оператор `filled` или `empty` (форма `{ key, filled|empty: <boolean> }`). `eq`/`neq`/`isTrue`/`isFalse` отклоняются при загрузке. Документы в форме операнда черновика 2.2 (`visibleWhen: { filled: k }`, [`scenario-dsl-2.2.md`](scenario-dsl-2.2.md)) базовый парсер пока не загрузит. Превьюер имеет смысл строить поверх парсера 2.2, когда форма операнда будет реализована (spec Appendix B).

## 5. Форматы вывода

- **Статический сайт** (`preview/`): `index.html` (список сценариев, сводный граф), страница на сценарий (SVG-граф + карточки экранов), JSON состояний для кликабельного режима. Без сервера: отправляется ссылкой (любой статический хостинг) или zip-архивом.
- **Картинки для статей**: PNG/SVG отдельных экранов и вариантов, Mermaid-исходник графа для вставки в Markdown.
- **CLI**: `loom preview <scenarios-dir> [--fragments dir] [--fixtures dir] [--messages file] [--out dir] [--format site|svg|mermaid]`. Поставка — исполняемый jar (или Gradle-задача) в новом модуле, например `scenario-engine-preview`. Отдельного CLI-модуля в репозитории сейчас нет.
- **Отчёт для ревью**: недостижимые шаги, `invoke`/`commit`/`load`/`source` без фикстур, Java-привязки, которые надо реализовать.

## 6. Этапы

| Этап | Содержание | Зависимости |
|------|------------|-------------|
| **MVP: статика** | Парсинг, граф (Mermaid/SVG), по одному экрану на шаг из фикстур, `variants`, отчёт о привязках, статический сайт | Парсер 2.1, фикстуры, HTML-макет из `ScreenView` |
| **Кликабельный проход** | Предвычисленный граф состояний: обход из `start` через `dispatch` по кнопкам, вариантам выбора и исходам `outcomes`, с ограничением глубины; переходы в браузере без сервера | Заглушки обработчиков и загрузчиков, `InMemoryScenarioStore` |
| **Живой режим** | Превью подключается к запущенному приложению: реальные контроллеры, данные и сообщения; тот же макет как отладочный «Telegram в браузере» | HTTP-адаптер на `ScreenView` + `InputEvents`; авторизация; только dev-профиль |

## 7. Открытые вопросы

1. Формат фикстур: файл на сценарий или общий на проект. Встраивать фикстуры в сам сценарий не предлагается: это нарушит закрытость схемы (spec §2.4).
2. Предвычисленные состояния или JS-интерпретатор в браузере. Предвычисление переиспользует движок, но может взорваться комбинаторно; нужен лимит и отчёт об обрезке.
3. Насколько макет должен быть похож на Telegram: тёмная/светлая тема, ширина кнопок, entity-разметка (`TelegramScreens` — готовая логика сегментов).
4. Ввод текста, дат и чисел в проходе: поле ввода с парсерами движка (`InputParserRegistry`) или готовые значения из фикстуры.
5. Как показывать переходы из `@OnStepEnter` и вето `@OnStepExit`: фикстура `enter:`/`exit:` с исходами на шаг?
6. Poll/quiz, изображения из classpath, Markdown-ресурсы: где превьюер берёт ресурсы без приложения (`ClasspathAssets` с каталогом).
7. Поведение до реализации 2.1: ждать парсер 2.1 или временно рендерить граф по одной схеме (Python/JS) без экранов.
8. Генерация фикстур-заготовок по сценарию (все `load`/`source`/`invoke` с пустыми значениями) — в CLI?

## 8. Место в роадмапе

Блок «0.6 tooling», после реализации DSL 2.1 в движке (парсер 2.1, render-time `load`, `commit`, toasts). Версия исходников — `0.2.0-SNAPSHOT`, в `CHANGELOG.md` она в разделе Unreleased; релиза `0.1.2` нет, в Maven Central артефактов нет. Рядом в том же блоке: проверка схемы в CI, agent skill, генерация заготовок фикстур. Живой режим зависит от HTTP-адаптера и может уйти в следующий релиз.
