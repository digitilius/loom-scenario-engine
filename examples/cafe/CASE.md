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

# Кафе Loom: один сценарий — два канала

Гость заказывает кофе в Telegram. Бариста прогоняет тот же заказ в CLI.
Это не два бота и не две админки. Это **один YAML**, один движок, два тонких адаптера.

Loom не рисует кнопки Telegram и не печатает `1) Меню`. Он отдаёт `RenderModel`.
Хост красит экран. Сценарий про заказ ничего не знает про long poll и stdin.

---

## Что продаём этим кейсом

| Фича движка | Где видно в кафе |
|-------------|------------------|
| Канал-агностичный runtime | Один граф: home → catalog → items → item → cart → checkout |
| Child scenario + load counter | «Корзина (3)» через `load: cartButton` и `textKey` + `args` |
| `choice` + провайдер | Категории и позиции из Java, не из YAML-списка |
| Pagination + details | Страницы меню и карточка блюда |
| `number` / `text` + validation | Количество 1–20, комментарий до 120 |
| `field` / `quote` / `pre` / `*bold*` | Цена, описание, чек, акцент в тексте |
| `invoke` + toast / `fail` | «Добавлено», пустая корзина не оформляется |
| `cancel` | Новый заказ, session scope живёт |

---

## 1. Welcome: разметка в теле, сценарий как кнопка

Экран «Кафе Loom». Жирный акцент в одной строке YAML. «Меню» пушит child.
«Корзина» тоже child — число в подписи приходит из overlay (`CartButtonLoader`).

```yaml
# scenario-home.yaml
welcome:
  load: cartButton
  body:
    - row:
        - text: "Добро пожаловать в *демо-кафе* сценариев."
    - toast: true
  actions:
    - row:
        - button:
            text: "Меню"
            action:
              type: scenario
              id: catalog
        - button:
            textKey: "Корзина ({0})"
            args:
              - ref: cart.count
            action:
              type: scenario
              id: cart
```

Адаптер получает entities (`BOLD` на «демо-кафе»), не HTML и не Markdown Telegram.
CLI печатает plain. Telegram кладёт `MessageEntity`. Сценарий один.

> **[СКРИН 01 — Home, два канала]**
>
> **Файл:** `images/01-home-cli-telegram.png`
>
> **Что снять:** один кадр, слева CLI (`Кафе Loom`, welcome с визуально выделенным «демо-кафе», пункты `1) Меню` `2) Корзина (0)` `3) Обновить`, промпт `>`), справа то же в Telegram (одно сообщение, inline-кнопки в том же порядке, «Корзина» без числа или с `(0)`).
>
> **Зачем:** доказательство «не два приложения». Одинаковая структура, разный paint.

---

## 2. Категория: choice из кода

Три категории — не зашиты в YAML. `source: menu-categories` зовёт `ChoiceProvider`.
Значения стабильные (`drinks`), подписи — для человека.

```yaml
# scenario-catalog.yaml
pick-category:
  body:
    - row:
        - text: "Что смотрим?"
  input:
    type: choice
    target: order.category
    source: menu-categories
  actions:
    - row:
        - button:
            text: "Позиции"
            action:
              type: scenario
              id: items
              header:
                inherit: true
```

После выбора режим становится `COMMAND`: можно идти в список.
`header.inherit` только наследует header-строки; `order.category` уже в scenario scope родителя и видна child через общий проход чтения `step → scenario → session`, а при `call`/`scenario` — через явный `in`, если нужно.

> **[СКРИН 02 — Категории]**
>
> **Файл:** `images/02-catalog-choice.png`
>
> **Что снять:** Telegram (или CLI) после «Меню»: заголовок «Категория», текст «Что смотрим?», три кнопки/номера «Напитки / Еда / Десерты», снизу «Позиции», «Корзина», «Назад». Лучше после тапа «Напитки» — выбранная категория видна как активный choice, «Позиции» ещё не нажаты.
>
> **Зачем:** choice — данные, actions — навигация. Не один плоский список всего меню.

---

## 3. Меню: страница и карточка

Пятнадцать позиций, `pageSize` 5. Провайдер `menu-items` режет окно и отвечает `count()`.
Движок рисует `|<< < > >>|`. Тап по блюду — не `goto`, а **details**: child `item`, выбранный id в scenario scope child.

```yaml
# scenario-items.yaml
list:
  input:
    type: choice
    target: order.itemId
    source: menu-items
    emptyState:
      text: "В этой категории пусто"
    details:
      scenario: item
      as: order.itemId
      header:
        inherit: true
    pagination:
      page: items.page
      first: { text: "|<<" }
      prev: { text: "<" }
      next: { text: ">" }
      last: { text: ">>|" }
```

Страница живёт в step scope (`items.page`). Вышли из карточки — список на той же странице.

> **[СКРИН 03 — Страница меню]**
>
> **Файл:** `images/03-items-page1.png`
>
> **Что снять:** категория «Напитки», страница 1: Эспрессо…Флэт уайт (5 штук с ценами), ряд пагинации, «Корзина» и «Назад». В Telegram — inline; в CLI — номера.
>
> **Зачем:** pagination как фича DSL, не самодельные «ещё 5».

> **[СКРИН 04 — Вторая страница]**
>
> **Файл:** `images/04-items-page2.png`
>
> **Что снять:** тот же чат/терминал после `>`: Чай и Какао (хвост категории), пагинация с активным «назад». Не новый сценарий — тот же step `list`.
>
> **Зачем:** страница в контексте, не в URL.

---

## 4. Карточка: поля, цитата, число

Child `item`. Enter-хук кладёт title / price / description в local.
Тело — `field` и `quote`. Ввод — `number` с границами. Невалидное число не пишет корзину.

```yaml
# scenario-item.yaml
qty:
  next: add
  body:
    - row:
        - field:
            source: item.title
            label: "Позиция"
    - row:
        - field:
            source: item.price
            label: "Цена, ₽"
    - row:
        - quote:
            text: "{0}"
            args:
              - ref: item.description
  input:
    type: number
    target: order.qty
    prompt:
      text: "Сколько штук? (1–20)"
    validation:
      min: 1
      max: 20
```

Шаг `add` — уже `COMMAND`: «В корзину» это `invoke`, не ещё один input.

```yaml
add:
  actions:
    - row:
        - button:
            text: "В корзину"
            action:
              type: invoke
              name: add-line
```

Контроллер патчит session scope корзины и делает `exit` с toast «Добавлено в корзину».
Feedback едет на **первый кадр после возврата** — снова список, не отдельный «успех».

> **[СКРИН 05 — Карточка блюда]**
>
> **Файл:** `images/05-item-qty.png`
>
> **Что снять:** Латте (или Эспрессо): header с названием, поля «Позиция / Цена», quote с описанием, промпт «Сколько штук? (1–20)». Telegram — то же сообщение, что и меню, после edit. CLI — quote с префиксом `>`.
>
> **Зачем:** `field` + `quote` + `{0}` из context, не хардкод в трёх местах.

> **[СКРИН 06 — Ошибка количества]**
>
> **Файл:** `images/06-item-qty-invalid.png`
>
> **Что снять:** ввод `0` или `21`. Экран тот же, корзина не выросла, виден parse/validation error (ключ движка или пустой ввод не проходит). Не уходить на `add`.
>
> **Зачем:** validation в YAML, хост только показывает.

> **[СКРИН 07 — Toast «в корзину»]**
>
> **Файл:** `images/07-added-toast.png`
>
> **Что снять:** сразу после «В корзину»: снова список напитков, inline-toast/quote «Добавлено в корзину», на кнопке корзины уже `(2)` (если qty=2) или `(1)`.
>
> **Зачем:** invoke + toast + обновлённый счётчик корзины в overlay на одном кадре.

---

## 5. Корзина: чек в `pre`, строки как choice

Кнопки YAML статичны. Строки — снова `choice`. Сначала выбрали линию, потом `+` / `−` / «Убрать».

```yaml
# scenario-cart.yaml
review:
  body:
    - row:
        - pre:
            text: "{0}"
            args:
              - ref: cart.summary
    - row:
        - toast: true
  input:
    type: choice
    target: cart.lineId
    source: cart-lines
    emptyState:
      text: "Корзина пуста"
```

`cart.summary` собирает контроллер. Пустой checkout не проходит: `go-checkout` делает `fail("Корзина пуста")` — **error toast** (inline quote при слоте `toast: true`), без записи `error.message` в context.

> **[СКРИН 08 — Корзина с позициями]**
>
> **Файл:** `images/08-cart-lines.png`
>
> **Что снять:** `pre`-блок чека (две строки + «Итого: … ₽»), choice линий «Латте × 2», кнопки `+ − Убрать`, «Оформить / Очистить / Назад». В Telegram моноширинный `pre`.
>
> **Зачем:** динамический чек без динамических YAML-кнопок.

> **[СКРИН 09 — Пустая корзина / отказ оформить]**
>
> **Файл:** `images/09-cart-empty-fail.png`
>
> **Что снять:** пустой `pre` «(пусто)», emptyState «Корзина пуста», после «Оформить» — inline error toast «Корзина пуста», шаг тот же.
>
> **Зачем:** `fail` оставляет пользователя на шаге.

---

## 6. Оформление: текст, skip, отмена корня

Комментарий — `text` + `maxLength`. «Без комментария» — invoke, не пустая строка
(пустая не считается заполненной, шаг не уедет в `next`).

```yaml
# scenario-checkout.yaml — note
note:
  next: confirm
  input:
    type: text
    target: order.note
    prompt:
      text: "Комментарий к заказу (необязательно)"
    validation:
      maxLength: 120
  actions:
    - row:
        - button:
            text: "Без комментария"
            action:
              type: invoke
              name: skip-note
```

Подтверждение пишет заказ в stdout хоста и чистит корзину. «Новый заказ» — `cancel`:
стек на home, `order.id` в session scope можно ещё показать в следующем визите.

```yaml
done:
  body:
    - row:
        - text:
            text: "Заказ *{0}* принят."
            args:
              - ref: order.id
    - row:
        - field:
            source: order.total
            label: "Сумма, ₽"
    - row:
        - quote:
            text: "{0}"
            args:
              - ref: order.note
  actions:
    - row:
        - button:
            text: "Новый заказ"
            action:
              type: cancel
```

> **[СКРИН 10 — Комментарий]**
>
> **Файл:** `images/10-checkout-note.png`
>
> **Что снять:** оформление, сверху тот же `pre` чека, промпт комментария, кнопки «Без комментария» и «Назад». CLI: подсказка «Текст или #номер кнопки».
>
> **Зачем:** input и actions на одном шаге.

> **[СКРИН 11 — Подтверждение]**
>
> **Файл:** `images/11-checkout-confirm.png`
>
> **Что снять:** чек + поле «Комментарий» (либо введённый текст, либо «—»), «Подтвердить» / «Назад» на `note`.
>
> **Зачем:** `goto` внутри сценария vs `exit` из child.

> **[СКРИН 12 — Заказ принят]**
>
> **Файл:** `images/12-done.png`
>
> **Что снять:** «Заказ *L-1001* принят.» с bold на id, сумма, quote заметки, кнопка «Новый заказ». Рядом (кроп или второе окно) строка лога `order L-1001 total=…`.
>
> **Зачем:** сайд-эффект в хосте, текст заказа — в YAML.

> **[СКРИН 13 — /start и cancel]**
>
> **Файл:** `images/13-telegram-start.png`
>
> **Что снять:** в середине корзины отправить `/start` — снова home, корзина в session scope не обязана исчезнуть (cancel чистит стек, не обязательно чек), одно живое сообщение, не хвост из десяти.
>
> **Зачем:** адаптер мапит `/start` → `CancelAction`, сценарий не знает Telegram.

---

## Как это устроено (для тех, кто уже купил идею)

```text
Telegram / CLI
    → InputEvent
    → ScenarioEngine.dispatch
    → HostEffects (toast)
    → ScreenView
    → paint
```

`instanceId`: `tg:<chatId>` или `cli:local`. Store — память. Контроллеры не импортируют Telegram.
Картинка шага и webhook в этот кейс не входят: кейс про граф и два paint, не про инфраструктуру.

Запуск: [README](README.md). Исходники сценариев: `src/main/resources/scenarios/`.

---

## Съёмка: чеклист

Положить файлы в `examples/cafe/images/` с именами из блоков выше. В этот документ вместо
цитаты `> **[СКРИН NN]**` вставить:

```markdown
![Home: CLI и Telegram](images/01-home-cli-telegram.png)
```

| # | Имя файла | Кадр | Обязательно |
|---|-----------|------|-------------|
| 01 | `01-home-cli-telegram.png` | CLI + Telegram, home | да |
| 02 | `02-catalog-choice.png` | категории | да |
| 03 | `03-items-page1.png` | 5 напитков + pager | да |
| 04 | `04-items-page2.png` | хвост после `>` | желательно |
| 05 | `05-item-qty.png` | карточка + quote | да |
| 06 | `06-item-qty-invalid.png` | qty вне 1–20 | желательно |
| 07 | `07-added-toast.png` | список + toast + Корзина (n) | да |
| 08 | `08-cart-lines.png` | pre-чек | да |
| 09 | `09-cart-empty-fail.png` | fail оформить | желательно |
| 10 | `10-checkout-note.png` | комментарий | да |
| 11 | `11-checkout-confirm.png` | confirm | желательно |
| 12 | `12-done.png` | L-* + лог | да |
| 13 | `13-telegram-start.png` | /start из глубины | желательно |

Формат: PNG, светлая тема Telegram, моноширинный CLI, без токена бота и личных ников в кадре.
Парные кадры 01 и 07 — главные для лендинга; остальные — для статьи/README.