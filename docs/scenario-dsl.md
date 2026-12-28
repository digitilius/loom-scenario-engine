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

# Scenario DSL Reference

| | |
|--|--|
| Version | 2.1 |
| Scope | All four published modules; YAML syntax is implemented by `scenario-engine` |
| Status | Implemented |

This document is the reference for the Scenario YAML the engine accepts, and
for the runtime behavior of that syntax. It is DSL 2.1, the version in the
history at the end of this page.

Planned extensions that the engine does not implement yet live in the DSL 2.2
draft: [spec/scenario-dsl-2.2.md](spec/scenario-dsl-2.2.md). This page
describes only what the engine does.

Application setup, controllers, adapters, and feedback delivery are covered by the
[getting started](getting-started.md), [controller](controllers.md),
[adapter kit](adapter-kit.md), [configuration](configuration.md), and
[feedback](feedback.md) guides.

## 1. Scenario document

The root YAML value is a mapping:

| Field | Required | Type | Meaning |
|-------|----------|------|---------|
| `id` | yes | string | Scenario identifier |
| `start` | yes | string | Initial step id; must exist in `steps` |
| `steps` | yes | map | Step id to step definition |
| `header` | no | list | Rows shared by the scenario |
| `resumable` | no | boolean | Resume hint for the blocking renderer API; default `false` |

For annotation-based bootstrap, `id` must equal the id on the associated
controller. The configured root scenario defaults to `home`.

```yaml
id: home
start: ask-name

header:
  - row:
      - text: "Example"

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

### 1.1 Step definition

| Field | Required | Type | Meaning |
|-------|----------|------|---------|
| `body` | yes | list | Body rows or fragment references; an empty list is valid |
| `actions` | no | list | Button rows or fragment references |
| `image` | no | map | Optional classpath image |
| `input` | no | map | Input declaration |
| `next` | no | string | Step reached after valid input or child completion |
| `call` | no | map | Child scenario called automatically after step enter |
| `load` | no | string | Name of a `@ScenarioLoad` method; data is resolved at render time into a per-dispatch overlay (not persisted) |
| `query` | no | string | Reserved value retained in the model; it has no engine behavior |

DSL 2.2 rejects legacy step fields and actions at load time (no deprecation
warnings): step `nextBy` and step `clear` yield `<path> has unknown field: …`;
`action.type: set` yields `<path> has unknown action type: set`. Use an
`input.commit` handler that returns `gotoStep(…)` instead of `nextBy`, an
`invoke` handler returning `stay()` with a patch instead of `set`, and
`@OnStepEnter` returning `stay().unset(key)` or `set(key, "")` instead of
step `clear`.

`next` must reference a step in the same scenario. `next` and
`input.details` cannot be set on the same step.

```yaml
summary:
  image:
    classpath: images/summary.png
  body:
    - row:
        - field:
            source: user.name
            label: "Name"
  actions:
    - row:
        - button:
            text: "Back"
            action:
              type: goto
              step: ask-name
```

`image.classpath` is required and non-blank. The engine exposes the path;
the adapter decides whether and how to load the resource. A step image
overrides the scenario header image.

### 1.2 Header

`header` entries have exactly one of `row`, `fragment`, or `image`. Header
rows use the same body items as step rows, except `poll`, `quiz`, and `toast`.
Buttons are not allowed. At most one header `image` may be declared.

Header rows render before step body rows. Header row ids are unique within
the header.

### 1.3 Child scenario call

A step-level call runs after its enter hook returns `STAY`:

```yaml
select-address:
  call:
    type: scenario
    id: address-picker
    header:
      inherit: true
  next: confirmation
  body: []
```

| Field | Required | Meaning |
|-------|----------|---------|
| `type` | yes | Must be `scenario` |
| `id` | yes | Child scenario id |
| `header.inherit` | no | Inherit ancestor header rows from the caller frame; default `false` |
| `in` | no | List of context keys copied from the caller into the child's scenario scope (§5.7.1 in DSL 2.2); default `[]` |

With `header.inherit: true`, inherited header rows render before the child's
own header rows. The nearest declared header image wins. The child local
context starts as a shallow copy of the parent local context.

On child `COMPLETE`, returned data is shallow-merged into the parent local
context. If the calling step has `next`, execution advances there; otherwise
the parent calling step is re-entered. `EXIT` returns to and re-enters the
calling step without merging completion data.

## 2. Rows and fragments

### 2.1 Rows

The short row form is a list of items:

```yaml
- row:
    - text: "Name:"
    - field:
        source: user.name
        showLabel: false
```

The mapping form adds visibility metadata:

```yaml
- row:
    id: optional-details
    visible: false
    items:
      - text: "Additional details"
```

| Row field | Required | Default |
|-----------|----------|---------|
| `items` | yes | — |
| `id` | no | — |
| `visible` | no | `true` |
| `visibleWhen` | no | — |

`visibleWhen` is a data-presence binding on one context key. Mapping-form
rows and buttons accept it. The mapping requires `key` and exactly one
operator.

```yaml
- row:
    visibleWhen:
      key: user.name
      filled: true
    items:
      - field:
          source: user.name
```

| Operator | `true` | `false` |
|----------|--------|---------|
| `filled` | visible when the key is filled | visible when the key is empty |
| `empty` | visible when the key is empty | visible when the key is filled |

`filled: false` is the same condition as `empty: true`. `empty: false` is
the same condition as `filled: true`. A value is filled when it is non-null
and its string form is not blank, so `false` and `0` are filled. A missing
key, `null`, `""`, and a blank string are empty.

A null flag (`filled:` or `empty:` with nothing after the colon) means
`true`. The loader logs one warning per path and asks for an explicit
`true`. A number, a string, a mapping, or a list is a load error:
`<path>.filled must be a boolean` (the same wording for `empty`).

`eq`, `neq`, `isTrue`, and `isFalse` are rejected at load with
`<path> has unknown key: <operator>`. Value-based visibility belongs in a
controller ([Visibility](controllers.md#visibility)): use `VisibilityPatch` or
expose a presence flag from `@ScenarioLoad` (for example
`ui.showAdvanced`) and bind `visibleWhen: { key: ui.showAdvanced, filled: true }`.
`Boolean.FALSE` in context counts as filled, so use a blank overlay value or
omit the key to hide; do not return `false` for a hide-when-false flag.
Visibility groups are not part of the DSL.

Effective visibility of an identified row or button is the Boolean
`__ui.visible.<id>` in the local context when that entry is present,
otherwise `visibleWhen` when declared, otherwise `visible`. A row or button
may declare both `visible` and `visibleWhen`; with no override,
`visibleWhen` decides.

Row ids must be unique across `body` and `actions` within one step. Header
ids are validated separately. A controller can override an identified row
or button through the public visibility patch API described in
[Controllers](controllers.md#visibility).

A row containing `separator`, `poll`, or `quiz` must contain only that item.

### 2.2 Fragments

Fragments are load-time templates. They expand to ordinary rows before the
scenario enters the runtime model.

Annotation bootstrap discovers fragment documents at
`classpath*:/fragments/**/*.{yaml,yml}`. Directory-based loading also
accepts a sibling `fragments` directory.

Fragment files use this shape:

```yaml
fragments:
  nav.confirm-cancel:
    params:
      - invokeName
    actions:
      - row:
          - button:
              text: "Confirm"
              action:
                type: invoke
                name: ${invokeName}
      - row:
          - button:
              text: "Cancel"
              action:
                type: cancel
```

Each fragment requires at least one of `body` or `actions`. The declared
`params` set must equal the set of `${name}` placeholders the fragment uses,
so an undeclared placeholder and an unused parameter are both load errors,
and `params` may be omitted only by a fragment without placeholders.
Duplicate parameter names are rejected. Arguments are scalar strings,
numbers, or booleans and are converted to strings during expansion.

A scenario references a fragment as a top-level section entry:

```yaml
actions:
  - fragment:
      name: nav.confirm-cancel
      arguments:
        invokeName: save-profile
```

| Reference field | Required | Meaning |
|-----------------|----------|---------|
| `name` | yes | Registered fragment name |
| `arguments` | when params exist | Exact parameter-to-scalar mapping |
| `id` | no | Row id override; fragment must expand to one row |
| `visible` | no | Row visibility override; fragment must expand to one row |

A body reference uses the fragment's `body`; an actions reference uses its
`actions`. A `fragment` key anywhere inside a fragment document is rejected
while the fragment is loaded, and `fragment` used as a row item is rejected
while the scenario is parsed, so a reference is only valid as a top-level
`body`, `actions`, or `header` entry.
`${param}` expansion is unrelated to runtime `{0}` message formatting.

## 3. Resolvable text

Text-bearing items use either literal `text` or localized `textKey`.
Scalar shorthand depends on the item:

| Location | Scalar meaning | Mapping |
|----------|----------------|---------|
| `text` | literal | `text`, optional `args`, optional `format` |
| `message` | key | exactly one of `text` or `textKey`, optional `args`, optional `format` |
| `button` | no shorthand | exactly one of `text` or `textKey`, optional `args` |
| input `prompt` | key | one of `message`, `textKey`, or `text`, optional `args`, optional `format` |
| input `emptyState` | key | exactly one of `text` or `textKey`, optional `args`, optional `format` |

Patterns use `java.text.MessageFormat` placeholders:

```yaml
- message:
    textKey: profile.greeting
    args:
      - ref: user.name
      - literal: 3
- text:
    text: "Balance: {0}"
    args:
      - ref: account.balance
        format: number
```

Each `args` entry is a mapping containing exactly one of:

```yaml
- ref: context.key
  format: date
- literal: "fixed value"
```

`ref` reads local context first and then global context. A missing or null
value becomes an empty string. `literal` accepts a string, number, or boolean
and does not resolve context.

Supported `format` values for `ref`:

| Token | Required value | Output |
|-------|----------------|--------|
| `number` | `Number` | Locale-aware number |
| `date` | `LocalDate` | Locale-aware date |
| `datetime` | `LocalDateTime` | Locale-aware date and time |
| `time` | `LocalTime` | Locale-aware time |

These four tokens are the whole set; any other `format` is a load error.
Formatting happens before `MessageFormat`. A null value becomes an empty
string without formatting, while a non-null value of the wrong type fails
rendering with `IllegalArgumentException` naming the format and the `ref`
path.

## 4. Body items

### 4.1 `text`

Literal text:

```yaml
- text: "Plain text"
- text:
    text: "Hello, {0}!"
    args:
      - ref: user.name
- text:
    text: "Create task"
    format: bold
```

`textKey` is not accepted for a `text` item.

Body `text` and `message` strings (and `quote` content, including toast
quotes) accept a Telegram-like inline subset. Markers are parsed on the
pattern **before** `{0}` substitution; `{0}` is an atom and is not markup.
Unmatched markers stay as characters. Escape with `\`: `\*` `\_` `\~` `\``
`\|` `\[` `\]` `\(` `\)` `\\`. Nested styles follow Telegram (`*_bold italic_*`). Inside
`` `code` `` and `pre` blocks, nested markup is ignored.

| Marker | Style |
|--------|--------|
| `*bold*` | bold |
| `_italic_` | italic |
| `__underline__` | underline |
| `~strike~` | strikethrough |
| `\|\|spoiler\|\|` | spoiler |
| `` `code` `` | inline code |
| `[label](url)` | link; label may nest styles |

A link URL ends at the `)` that balances its `(`, so
`[Foo](https://ru.wikipedia.org/wiki/Foo_(bar))` is one link. An unbalanced
`(` inside the URL leaves the whole construct as literal text; escape it as
`\(` to keep it in the URL.

Buttons and input prompts do not apply this markup. Field labels are
markup-parsed only when `valueStyle` is `bold`, `code`, or `quote`. The
default `plain` leaves marker characters and backslashes literal. `2 * 3`
(spaces around `*`) stays plain. `message`, `text`, and input prompts may set
whole-string styles with `format` instead (see [7.3](#73-prompt-and-defaults)).
Do not wrap copy in `*...*` when `format: bold` is set.

### 4.2 `message`

Localized key shorthand or an explicit literal/key mapping:

```yaml
- message: screen.title
- message:
    textKey: screen.subtitle
- message:
    text: "Literal copy"
- message:
    textKey: scenario.create_task.title
    format: bold
```

`format` uses the same tokens as `prompt.format`. Scalar `message: key` has
no format. `message` is allowed in body and header rows, not action rows.

### 4.3 `field`

`field` displays a context value:

```yaml
- field:
    source: profile.name
    labelKey: profile.name.label
    hideWhenEmpty: true
```

| Field | Required | Default | Meaning |
|-------|----------|---------|---------|
| `source` | yes | — | Flat context key |
| `label` | no | source key | Literal label |
| `labelKey` | no | source key | Localized label |
| `args` | no | empty | Label arguments; requires `label` or `labelKey` |
| `showLabel` | no | `true` | Render label with the value |
| `hideWhenEmpty` | no | `false` | Omit until the value is non-null/non-blank |
| `boolean` | no | default yes/no keys | Custom boolean labels |
| `valueStyle` | no | `plain` | `plain` renders `label: value` with no styles and does not parse the label. `bold` and `code` style the value only and parse the label. `quote` puts the label on its own line and the value in a block quote. The value is never parsed as markup |

`plain` is the default when `valueStyle` is omitted. `bold`, `code`, and `quote` apply only when set. For `quote`, formatting spans come from the flat context key `<source>.entities` (a JSON array of `{offset, length, style, url?}`). Spans that fall outside the value are dropped. `plain`, `bold`, and `code` do not read that key.

`label` and `labelKey` are mutually exclusive.

Boolean values use localized yes/no labels. Custom keys:

```yaml
- field:
    source: profile.active
    label: "Active"
    boolean:
      yes: status.enabled
      no: status.disabled
```

The `boolean` mapping requires both `yes` and `no`. A non-boolean value fails
rendering when boolean formatting applies.

### 4.4 `separator`

```yaml
- separator:
    symbol: "-"
    repeat: 20
```

Both fields are optional. `symbol` defaults to `-`; `repeat` defaults to
`20` and must be an unquoted, non-negative whole number — `repeat: "20"` and
`repeat: 1.5` are load errors. A separator is body-only and must be the sole
item in its row.

### 4.5 `markdown`

```yaml
- markdown: help/default.md
- markdown:
    ref: selectedHelpPath
```

The scalar is a literal classpath path. The mapping resolves a flat context
key to a path. The engine emits the path as a Markdown body block; the
adapter loads and renders it. Markdown is allowed in body and header rows.

### 4.6 `quote`

A blockquote body item (same output type as inline toast). Allowed in body
and header; not in actions. Must be the sole item in its row.

```yaml
- quote: "Проверьте данные"
- quote:
    text: "Было: _{0}_"
    args:
      - ref: old.value
```

A scalar is a literal. A mapping is `text` or `textKey` with optional `args`.
Inline markup applies. The engine emits a quote body block with optional
entities.

### 4.7 `pre`

A preformatted (code) block. Same placement rules as `quote`. Nested inline
markup is not parsed; `{0}` still substitutes.

```yaml
- pre:
    text: |
      GET /orders/{0}
    language: http
    args:
      - ref: order.id
- pre: "plain dump"
```

`language` is optional and is passed through for host syntax highlighting.

### 4.8 `poll`

A regular poll is adapter-rendered output:

```yaml
- poll:
    question: survey.color.question
    options:
      - "Red"
      - textKey: survey.color.blue
    isAnonymous: false
    allowsMultipleAnswers: true
```

| Field | Required | Meaning |
|-------|----------|---------|
| `question` | yes | Scalar key, or `text`/`textKey` mapping with optional `args` |
| `options` | yes | 1–12 literal scalars or `text`/`textKey` mappings with optional `args` |
| `isAnonymous` | no | Adapter-facing nullable flag |
| `allowsMultipleAnswers` | no | Adapter-facing nullable flag |

The poll must be the sole item in its row, is not allowed in headers or
actions, and a step may contain at most one `poll` or `quiz`. Poll responses
are owned by the adapter; this DSL item does not declare an input target.

### 4.9 `quiz`

```yaml
- quiz:
    question:
      text: "2 + 2 = ?"
    options:
      - "3"
      - "4"
    correct: 2
    explanation: quiz.answer.explanation
```

`quiz` follows the poll rules with these differences:

| Field | Required | Meaning |
|-------|----------|---------|
| `correct` | yes | One-based option number; an unquoted whole number |
| `explanation` | no | Scalar key, or `text`/`textKey` mapping with optional `args` |

`allowsMultipleAnswers` is not accepted for a quiz.

### 4.10 `toast` placeholder

An inline feedback slot is body-only:

```yaml
- toast: true
- toast: {}
- toast:
    id: feedback
```

A rendered frame — the scenario header plus the step body — may contain at
most one slot. With active inline feedback, the slot emits a quote body
block. Without feedback it emits nothing. If a step body has no slot, active
inline feedback is placed ahead of the first body block, below the header
rows.

A slot in a `header` entry is a load error rather than a placeholder that
stays empty: the engine offers the inline quote to body rows only, so a
header slot could never be filled.

Action-level feedback syntax is defined in
[section 6.2](#62-invoke-feedback).

## 5. Action items

Only `button` produces output in `actions` rows:

```yaml
- button:
    id: save
    visible: true
    textKey: nav.save
    args:
      - ref: pending.count
    action:
      type: invoke
      name: save
```

| Field | Required | Default |
|-------|----------|---------|
| exactly one of `text`, `textKey` | yes | — |
| `action` | yes | — |
| `args` | no | empty |
| `id` | no | — |
| `visible` | no | `true` |
| `visibleWhen` | no | presence binding; see [Rows](#21-rows) |

Legacy `command` fields are rejected; adapters receive typed actions. A
`text` item in an actions row is accepted for compatibility but ignored;
new documents must not use inert action-row text.

## 6. Actions

Every action mapping requires `type`:

| Type | Fields | Runtime effect |
|------|--------|----------------|
| `goto` | `step` | Move to another step in the current scenario |
| `scenario` | `id`, optional `header.inherit`, optional `in`, optional `count` | Push a child scenario |
| `invoke` | `name`, optional `argument`, optional `count`, `toast`, `sticker` | Call a controller action |
| `exit` | none | Pop a child; root behavior follows runtime context policy |
| `cancel` | none | Clear the frames and start the configured root; the global context survives |

```yaml
action:
  type: goto
  step: summary
```

```yaml
action:
  type: scenario
  id: address-picker
  header:
    inherit: true
  count: true
```

```yaml
action:
  type: invoke
  name: save
  argument: draft
```

`argument`, when present, is a string separate from `name`.

Invoke handlers are scoped by scenario id. Resolution checks the current
scenario first and then the optional generic controller. Exact names are
preferred. For legacy compatibility only, a missing action named
`prefix:suffix` may resolve a handler registered as `prefix`; new scenarios
should use `name: prefix` with `argument: suffix`.

`count: true` is accepted only on `scenario` and `invoke`. A matching
`Countable` may append ` (n)` to the resolved button label. Missing or failing
count support leaves the label unchanged.

### 6.1 Navigation order

Moving away from a step runs its exit hook, performs navigation, and then
runs the destination enter hook. `goto` to the already-current step does not
run exit or enter again.

`COMPLETE` on a child returns to its parent. `COMPLETE` on the root restarts
the root. `exit` on the root either finishes or restarts according to
`ScenarioRuntimeContext.dismissOnRootExit()`. Restarting the root keeps the
global context; only `dismissOnRootExit: true` ends the session and clears
it.

Every path that leaves a step runs that step's exit hook exactly once,
including a root `complete` and a root `exit`. A `FAIL` returned by the exit
hook cancels the transition and leaves the user on the step, so a `cancel`
button is not a way around it. Transition depth is bounded: 64 chained
transitions, 32 skipped input steps, or 32 nested scenario frames raise
`ScenarioRuntimeException`.

### 6.2 Invoke feedback

Toast shorthand is a localized key:

```yaml
toast: profile.saved
```

Full toast:

```yaml
toast:
  type: success
  message:
    textKey: profile.saved
  channel: inline
  ttl: 3s
  persist: false
```

| Toast field | Required | Values/default |
|-------------|----------|----------------|
| `message` or `messageKey` | yes | Scalar `message` is also treated as a key |
| `type` | no | `info`, `success`, `warning`, `error`; default `info` |
| `channel` | no | `inline`, `bubble`, `callback`; omitted renders inline |
| `ttl` | no | Non-negative milliseconds or `Nms`, `Ns`, `Nm`, `Nh`; default 3s, always dropped for `callback` |
| `persist` | no | `true` removes TTL and preserves inline feedback across renders |

`message` may be a mapping with exactly one of `text` or `textKey`. Toast
messages do not accept `args`.

Sticker shorthand selects a host-defined pool:

```yaml
sticker: profile.saved
```

Full sticker:

```yaml
sticker:
  source:
    type: emoji
    value: "✅"
  ttl: 8s
```

`sticker` requires exactly one of `pool` or `source`. A source is
`{ type: emoji, value: ... }` or `{ type: file, path: ... }`. TTL uses the
same duration syntax and defaults to 8s.

Feedback is emitted only when the invoke succeeds. Feedback returned by the
controller takes precedence over YAML feedback. Delivery and persistence
semantics are described in [Feedback](feedback.md).

## 7. Input

### 7.1 Input mapping

| Field | Required | Meaning |
|-------|----------|---------|
| `type` | yes | `text`, `number`, `date`, `time`, `date_time`, `datetime`, `choice`, `boolean`, or `none` |
| `target` | unless `none` | Flat local-context key; required when `commit` is set |
| `source` | for `choice` | Provider id string, inline `enum`, or inline `options` (see [§7.5](#75-choice)) |
| `commit` | no | Action name resolved like `invoke`; the handler receives the accepted value and must not rely on `target` being written |
| `prompt` | no | Prompt text while waiting |
| `emptyState` | no | Choice-only empty message |
| `pagination` | no | Choice-only pagination |
| `details` | no | Choice-only child scenario |
| `validation` | no | Rules for `text`, `number`, or `date` |
| `default` | no | Adapter prefill; never writes context |

`datetime` is an alias of `date_time`. `input.next` is rejected; use
step-level `next`. `boolean` rejects `source` and `validation`.

### 7.2 Interaction modes and storage

| Condition | Mode |
|-----------|------|
| Unfilled `text`, `number`, `date`, `time`, or `date_time` target | `INPUT` |
| Unfilled `choice` or `boolean` target | `CHOICE` |
| No awaiting target or target already filled | `COMMAND` |

A value is filled when it is non-null and, for strings, non-blank. Valid
input is stored in the current frame's local context. Stored Java values are:

| Input | Stored value |
|-------|--------------|
| `text` | Trimmed `String` |
| `number` | `Long` |
| `date` | `LocalDate` |
| `time` | `LocalTime` |
| `date_time` / `datetime` | `LocalDateTime` |
| `choice` | Selected option value as `String` |
| `boolean` | `Boolean` |

Number input ignores embedded spaces before parsing. Date input is
day-first: a one- or two-digit day, one separator, a one- or two-digit
month, and optionally one separator and a one- to four-digit year. A
separator is exactly one space, `.`, `-`, or `/`, so `5 7`, `5.7.26`,
`5-7-2026`, `5/7/26`, and the mixed `5.7/2026` are accepted, while a
repeated separator (`5..7.2026`, `5 . 7 . 2026`), a leading or trailing one
(`.5.7.2026`, `5.7.`), and a signed or zero-padded-to-three component are
rejected as invalid input. Surrounding whitespace is trimmed first. The year
is optional; an omitted year is the current year of the configured `Clock`,
a two-digit year 00–49 becomes 2000–2049, and 50–99 becomes 1950–1999. Time
accepts an hour or `H:mm`/`H.mm`. Date-time is a date, a space, and a time.

After valid input, step-level `next` is followed when present. On entering
an input step whose target is already filled, the engine also follows
`next`. A chain of more than 32 consecutive skips is a cycle in the document
and raises `ScenarioRuntimeException` naming the scenario and step. For
`details`, the local target is used for this check.

Blank or invalid text leaves state unchanged and re-renders. Parse or
validation failure sets global `error.message`; a later successful text
input replaces it with an empty string. Invalid choice and boolean values
are ignored and re-rendered.

The parse-error text is the only message the engine writes itself. It is the
resolved value of the message key `scenario.input.parse-error`
(`ScenarioEngine.PARSE_ERROR_MESSAGE_KEY`), looked up through the host
`ScenarioMessageResolver`. Without a render context, without a resolver, or
when the resolver echoes the key back, the engine falls back to the English
default `ScenarioEngine.PARSE_ERROR_MESSAGE`. A validation failure is
different: it stores the raw key from `ValidationErrorKeys`, such as
`scenario.input.validation.text.maxLength`, and the host resolves it while
rendering.

### 7.3 Prompt and defaults

```yaml
input:
  type: date
  target: booking.date
  prompt:
    textKey: booking.date.prompt
    format: [bold, italic]
  default: today
```

`prompt.format` styles the entire resolved prompt. Write a single token
(`format: italic`) or a list (`format: [bold, italic]`). Allowed tokens are
`bold`, `italic`, `underline`, `strikethrough`, and `spoiler`, in any subset
and any order. `code` is allowed only by itself. An unknown token, `bald`, a
comma-separated string such as `"bold, italic"`, an empty list, or `code`
combined with another token is a load error. Omit `format` to keep the
prompt plain. Inline `*_` markers in prompt copy are not parsed.

`default` only populates the adapter-facing initial value. It is not
submitted, does not fill `target`, and does not change interaction mode. An
existing filled target takes precedence.

For `date`, a default is an ISO date or `today`/relative boundary such as
`+7d`, `-1m`, or `+1y`. Quote an ISO date: unquoted `default: 2026-07-12` is
read by YAML as a timestamp rather than a string and is rejected, so write
`default: "2026-07-12"`. Other input types retain string, number, or boolean
scalar defaults as written.

### 7.4 Validation

```yaml
input:
  type: text
  target: profile.name
  validation:
    minLength: 1
    maxLength: 80
```

| Input | Rules |
|-------|-------|
| `text` | Non-negative `minLength`, `maxLength` |
| `number` | Integer `min`, `max` |
| `date` | `minDate`, `maxDate` using `"today"` or a signed `"N[dmy]"` |

When both bounds exist, minimum cannot exceed maximum for text and number.
Date bounds are inclusive and resolved against the runtime clock.
Validation is not accepted for other input types. An unknown key inside
`validation` is a load error.

All four numeric bounds must be written as unquoted whole YAML numbers, so
`maxLength: "80"`, `max: "100"`, `minLength: 1.5`, and `min: 1.5` are load
errors rather than coerced or truncated values. A `min`/`max` bound must
also fit in a 64-bit integer.

A date bound is always quoted, because it is an expression and not a date:

```yaml
validation:
  minDate: "today"
  maxDate: "+7d"
```

`minDate` and `maxDate` accept only `"today"` and a signed offset
(`"+7d"`, `"-1m"`, `"+1y"`); a calendar date is not a valid bound. An
unquoted `maxDate: 2026-07-12` is read by YAML as a timestamp, and the loader
says so and repeats the expected forms.

### 7.5 Choice

```yaml
input:
  type: choice
  target: project.id
  source: projects
  emptyState: projects.empty
```

`source` is one of:

1. A registered choice provider id (string), as above.
2. An inline enum: `source: { enum: <FQCN>, values: [CONST, …], textKeyPattern: "…" }`
   (optional `textKeyPattern`; constants must exist on the classpath).
3. Inline static options: `source: { options: [{ value: …, text | textKey: … }, …] }`
   with unique `value` strings.

A provider-backed source returns ordered options from Java. Enum and static
options are built by the engine without a provider. Option values must be
stable and unique. The engine re-resolves options before selection; a value
outside the currently valid set is ignored.

A mapping `emptyState` accepts the same whole-string `format` as
`prompt.format` in [§7.3](#73-prompt-and-defaults): one token, or a non-empty
list, with `code` only alone. A bad token, an empty list, or `code` combined
with another token fails to load and the message names `format`. A scalar
`emptyState: projects.empty` has no format. The styles cover the whole
resolved empty message (`emptyFormat` on the screen view). Argument `format`
(`number`, `date`, `datetime`, `time`) is independent of that list.

When there is exactly one option, the engine auto-selects it only if
`prompt`, `pagination`, and `details` are all absent.

Pagination:

```yaml
pagination:
  page: projects.page
  pageSizeKey: list.pageSize
  first: nav.first
  prev: nav.previous
  next: nav.next
  last: nav.last
  inactiveLabel: nav.unavailable
```

`page` is a global-context key containing a zero-based index.
`pageSizeKey` defaults to `list.pageSize`; a missing or invalid size falls
back to 5. `first`, `prev`, `next`, and `last` are required resolvable
messages. `inactiveLabel` defaults to `nav.no_page`.

Each of those five labels accepts the same whole-string `format` as
`emptyState` when it is written as a mapping. A scalar label
(`first: nav.first`) has no format. An enabled page button uses its own
label's styles. A disabled page button uses `inactiveLabel`'s styles when
that text replaces the label. A pagination block with no `format` keys loads,
and every style list is empty.

Details navigation:

```yaml
details:
  scenario: project-details
  as: selected.project.id
  in: [family.id]
  header:
    inherit: true
```

The shorthand is `details: project-details`. After a valid selection, the
engine calls the child scenario. Optional `in` copies caller keys into the
child's scenario scope first; then the selected value is written under `as`
when set, otherwise under the choice input's `target` (and wins on the same
key).

`globalTarget` is **deprecated**
but still loads with a deprecation warning; prefer `as`. A `details` mapping
must not contain both `as` and `globalTarget` (load error).

### 7.6 Boolean

Boolean input is a built-in two-option choice. Adapters receive option
values `"true"` and `"false"` with localized `nav.yes` and `nav.no` labels.
The engine stores `Boolean.TRUE` or `Boolean.FALSE`. Other values are
ignored.

## 8. State and rendering contracts

Runtime state consists of a stack of scenario frames and one global context:

```text
ScenarioStack
├── global context
└── frames
    └── current frame
        ├── scenario id
        ├── step id
        └── local context
```

Context keys are flat strings. `profile.name` is one key, not object
traversal. Reads prefer current-frame local context over global context.
`goto` preserves the current local context. A child normally starts with an
empty local context; `header.inherit: true` seeds it from the parent.

The engine persists the complete stack through `ScenarioStore` under the
runtime `instanceId`. A push adapter starts or restores state by dispatching
a render event. The blocking renderer API additionally uses `resumable` to
decide whether to ask before restoring.

Engine output is channel-neutral:

| Output | Meaning |
|--------|---------|
| body text blocks | Plain text, rich text with entities, Markdown resource, quote, or pre |
| fields | Structured rendered field values |
| action rows | Labels paired with typed actions |
| input | Type, target, options, prompt, empty state, pagination, initial value |
| interaction mode | `INPUT`, `CHOICE`, or `COMMAND` |
| image classpath | Optional resource path |
| poll | Optional regular poll or quiz model |

Messages, labels, and arguments are resolved before output. Choice option
keys are resolved while composing the adapter keyboard. Locale and message
lookup come from `ScenarioRenderContext`; absent lookup leaves the raw key.

The public integration boundary is `InputEvent` into `ScenarioEngine` and
`EngineResult`/`RenderModel` out. Adapter behavior is specified in
[Adapter kit](adapter-kit.md).

## 9. Parse and runtime constraints

- Required fields and validated nested keys fail fast during YAML loading.
  Every load failure is a `ScenarioParseException` naming the document and the
  path of the offending value.
- `start`, step-level `next`, and the `step` of every `goto` must reference
  known steps of the same scenario. All three are checked while loading, so a
  dead `goto` fails at startup rather than on the first click.
- A repeated mapping key is rejected instead of keeping the last occurrence,
  which is what used to make two steps sharing an id collapse into one. A
  fragment file with no content is an error, not a silently skipped file.
- Unknown keys are rejected in the scenario root, a step, `image`, `call`,
  `header.inherit`, a row, `input`, `validation`, `pagination`, `details`, an
  action mapping, `toast`, `toast.message`, `sticker`, `sticker.source`, a
  `button`, a `field`, a `separator`, `markdown`, a `toast` slot, a `ref`
  argument, and the root of a fragment file. A misspelled `resumeable` or
  `nxt` fails with its path instead of being ignored.
- Identifiers and structural strings must be strings: `id: 123`,
  `start: 2`, or a non-string `target`, `source`, `query`, row id, or message
  key is a type error — quote a value that looks like a number, a boolean, or
  a date. Text that is rendered (`text`, `label`, `symbol`, `quote`, `pre`,
  poll and quiz options) still accepts unquoted numbers and booleans.
- Loader limits are pinned by the engine rather than inherited from the YAML
  library: 2 MiB of source per document, 50 aliases per collection, and 50
  levels of nesting.
- Controller id must match scenario id during annotation bootstrap.
- An `@OnStepEnter` or `@OnStepExit` whose step id is not one of that
  scenario's steps fails bootstrap and hot deploy with `ScenarioParseException`.
  A generic controller (`"*"`) is not checked. `@OnReturn` is not part of this
  check.
- Referenced choice sources must exist during bootstrap, and again when a
  definition is hot-deployed.
- Unknown invoke actions fail and set `error.message` to the resolved
  `scenario.action.unknown` text.
- A persisted step id that the current definition no longer contains raises
  `ScenarioRuntimeException`; the host clears or migrates such sessions.
- A choice `source` without a registered provider, a provider returning
  duplicate or `null` option values, and a `Countable` that throws raise
  `ScenarioRuntimeException` naming the scenario and step instead of rendering
  a degraded screen.
- A scenario has one sequential stack path; there are no loops, parallel
  branches, conditions, expressions, database queries, API calls, or
  arbitrary scripts in YAML.
- Layout is a flat sequence of rows; fragments do not add runtime nesting.
- `query` has no runtime effect.
- Poll and quiz delivery/answers are adapter-owned.
- Media support is limited to an optional image path, Markdown resource
  path, and preformatted body text; loading of classpath files is
  adapter-owned. Inline markup is engine-parsed into entities.
- Completing the root restarts it. Root exit behavior is runtime-policy
  dependent.
- Business logic and dynamic navigation belong in controllers.

## 10. Stable contracts

The compatibility surface of DSL version 2.0 is:

1. The YAML shapes and defaults in this document.
2. Typed action mapping for `goto`, `scenario`, `invoke`, `exit`, and
   `cancel`.
3. Flat context keys with local-before-global resolution.
4. Load-time fragment expansion.
5. Scenario-scoped controller actions with generic-controller fallback.
6. The `InputEvent` to `EngineResult` adapter boundary.
7. Fail-fast parsing and bootstrap validation described above.

The colon-prefix invoke lookup is legacy compatibility, not a pattern for
new DSL.

## 11. Evolution policy

Changes that alter accepted YAML, defaults, state transitions, or the stable
contracts require:

- compatibility analysis against this reference;
- migration notes for affected scenarios, controllers, or adapters;
- an updated DSL version.

Additive syntax may keep the current major version when existing documents
retain their behavior. Breaking contract changes require an explicit
version increment and migration notes in [CHANGELOG](../CHANGELOG.md).

### 11.1 Version history

| Version | Change |
|---------|--------|
| 2.2 | Step `load` is a render-time overlay (memoized per dispatch): see [spec §4.3](spec/scenario-dsl-2.2.md#43-load). Only scalar `load: <name>`; mapping `{name, scope}` is rejected. Legacy step `nextBy`, step `clear`, and `action.type: set` are rejected at load. |
| 2.1 | `visibleWhen` presence operators `filled` / `empty` on `{ key, <operator>: <boolean> }`: a boolean `false` selects the opposite presence test, and a null flag means `true` with a load-time warning. `eq` / `neq` / `isTrue` / `isFalse` are rejected at load; value comparisons belong in controllers (`VisibilityPatch` or `@ScenarioLoad` presence flags). Visibility groups are not part of the DSL. Added step `load` / `@ScenarioLoad`, choice `source.enum` / `source.options`, and buffered `input.commit` with a typed handler parameter; pre-2.1 documents used `action.type: set`, step `clear`, and `nextBy`, which DSL 2.2 rejects. |
| 2.0 | Narrowed accepted YAML: unknown keys, repeated keys, non-string identifiers, quoted or fractional numeric fields, and unquoted date boundaries are rejected; `goto` targets are validated while loading; loader size, alias, and nesting limits are pinned; a link URL balances its parentheses |
| 1.7 | Added Telegram-like inline markup in body `text` / `message` / `quote`, plus the `quote` and `pre` body items |

2.0 is not additive, which is why the major version changes even though no
syntax was redesigned. No document that loaded *and* was written as this
reference describes changes meaning, but a document that relied on ignored
keys, a duplicate key, an unquoted identifier, or a coerced number now fails
to load. The migration notes in [CHANGELOG](../CHANGELOG.md) list the exact
forms to fix.
