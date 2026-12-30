# Schema notes: `scenario-dsl-2.2.schema.json`

| | |
|--|--|
| Schema | `spec/scenario-dsl-2.2.schema.json` (JSON Schema draft 2020-12) |
| Normative source | `spec/scenario-dsl-2.2.md` (DSL 2.2 draft). If the two disagree, the spec wins and the schema is the bug. |
| Maintenance | The schema is checked into this repository and updated when the DSL 2.2 draft changes. |

## 1. How to apply the schema

1. **One schema for both document kinds.** A root that has `fragments` is checked as a fragment document (§8.2). Any other root is checked as a scenario document (§3).
2. **Load as YAML 1.1, like the engine.** The engine reads YAML with SnakeYAML, which is YAML 1.1. Unquoted `2026-01-01` is a timestamp, and `yes`/`no`/`on`/`off` are booleans. Validators MUST reproduce this, or they will accept documents the engine rejects.
3. **Normalise `field.boolean` keys (spec §2.6.1, §10.4).** A bare `yes:` / `no:` key reaches the engine as `true` / `false`, and the engine maps it back (`ScenarioItemParser.normalizeBooleanFormatKey`). JSON has no boolean keys, so the validator MUST do the same mapping before validating. Any other non-string mapping key becomes an unknown key.
4. **Repeated keys (§2.2).** JSON Schema cannot detect a repeated key, because a YAML parser has already merged it. Validators that care about duplicate keys must report them from the YAML node tree before schema validation.

## 2. What the schema enforces

- **Closed key sets.** Every mapping that the spec defines as closed has `additionalProperties: false`: root, step, call, image, input, validation (per type), pagination, details, choice source (each form), row mapping, item, field, separator, markdown, poll, quiz, toast slot, button, every action type, toast and sticker feedback, `visibleWhen`, args, fragment reference, fragment, header entry.
- **Rejected constructs (§17) fail validation:**

| Construct | Schema failure |
|-----------|----------------|
| step `nextBy` | step `additionalProperties` |
| action `type: set` (and its `patch` / `reload` / `local`) | `action.type` enum |
| step `clear` | step `additionalProperties` |
| `visibleWhen` `eq`, `neq`, `isTrue`, `isFalse` | `visibleWhen` `additionalProperties` |
| `visibleWhen` `{ key, filled/empty: <value> }` | `additionalProperties` (`key`); value must be a string; `maxProperties: 1` |
| `load: { name, scope }` | `load` must be a non-blank string |
| `visible` together with `visibleWhen` on a row mapping or button (§7.2.2, Q6) | `not: { required: [visible, visibleWhen] }` |
| `count` on an action (§12.3) | per-type action `additionalProperties` |
| `details.globalTarget` (§13.10) | `details` `additionalProperties` |
| reading `error.message` (`readKey` in the schema) | `not: { const: error.message }` on `field.source`, args `ref`, `markdown.ref`, `visibleWhen.filled` / `empty`; forbidden because a 2.2 engine does not write `error.message` (§5.10) |

- **Placement (§10.1).**
  - `button` is allowed only in action rows.
  - `poll`, `quiz`, and `toast` are allowed only in step and fragment bodies, not in the header.
  - Action rows accept only `button`; `text` there is a load error (§10.1, §17, resolved Q15).
- **Row rules (§7).**
  - Every entry has exactly one key.
  - A `separator`, `poll`, `quiz`, `quote`, or `pre` item must be the only item of its row.
  - A header has at most one `image` (`maxContains: 1`).
  - Fragment references accept no `visibleWhen`.
  - Fragment documents contain no `fragment` key.
- **Text (§9).**
  - Resolvable texts take exactly one of `text` / `textKey`; `input.prompt` takes exactly one of `message` / `text` / `textKey`.
  - `format` is allowed on `text`, `message`, `input.prompt`, `input.emptyState`, and pagination labels. It is a token or a non-empty token list, and `code` must stand alone.
  - `format` is rejected on poll and quiz text (`keyText` has no `format`).
  - Each arg has exactly one of `ref` / `literal`, and an arg `format` is one of `number`, `date`, `datetime`, `time`.
- **Field (§10.4).**
  - `source` is required.
  - `label` and `labelKey` are mutually exclusive.
  - `args` requires a label.
  - `boolean` requires both `yes` and `no`.
  - `valueStyle` is one of `plain`, `bold`, `code`, `quote`. An omitted `valueStyle` means `plain`.
- **Actions (§12).** Each type has its own closed key set. `count` is rejected on every action type (§12.3, §17). Duration is an integer ≥ 0 or `^\d+(ms|s|m|h)$` (case-insensitive).
- **Input (§13).**
  - `target` is required unless the type is `none`.
  - `source` is required for `choice`. `source`, `emptyState`, `pagination`, and `details` are allowed only on `choice`.
  - `prompt` and `commit` are rejected on `none`.
  - `validation` is allowed only on `text`, `number`, and `date`, with per-type keys. Date bounds are quoted `today` or `±N[dmy]`.
  - `commit` and `details` are mutually exclusive.
- **Step (§4).**
  - `body` is required.
  - `load` is scalar.
  - `next` is rejected when `input.details` is present.
  - `call.type` is `scenario`.
  - `in` on `call`, `scenario` actions, and `details` is a list of unique identifiers (§5.7.1). `details` accepts `as`, `in`, `header` (§13.10).
- **Counts and bounds.**
  - Integers must be unquoted.
  - Counts fit `int`, and bounds fit `long`.
  - A poll or quiz has 1–12 options.
  - Quiz `correct` ≥ 1.

## 3. What the schema cannot express (checked outside JSON Schema)

The following are enforced when a document is loaded, at bootstrap (startup or hot deploy; §15), or at runtime, depending on the check. A document that passes the schema can still fail them.

| Check | Spec | Why not in the schema |
|-------|------|------------------------|
| `start` names a key of `steps` | §3 | cross-reference to sibling keys |
| `next` and `goto.step` name a step of the same scenario | §4, §12 | cross-reference |
| `call.id` and `details` scenario name a registered scenario | §4.2, §13.10 | needs the set of all loaded documents |
| `scenario` action `id` names a registered scenario | §12, §15 | planned for bootstrap (today only `call` and `details` are checked) |
| Scenario `id` equals the bound controller id | §3, §15 | Java binding |
| Row ids unique across a step's `body` and `actions`; header row ids unique within the header | §6.2, §7.1 | uniqueness across nested values |
| At most one `poll`/`quiz` per step body | §10.8 | counting across rows (and across expanded fragments) |
| At most one `toast` placeholder per frame (header plus body) | §10.9 | counting across header and body |
| Fragment name registered; `arguments` keys equal `params`; `params` equal the `${…}` placeholders used | §8.2, §8.3 | cross-document, and placeholders live inside strings |
| Fragment reference `id` / `visible` requires a single-row expansion with no id conflict | §8.3 | depends on the expansion |
| Fragment used in a header expands only header-legal items; an `actions` reference needs `actions` rows, a body reference needs `body` rows | §6.2, §8.3 | depends on the expansion |
| `load` names exactly one `@ScenarioLoad` method with a valid signature | §4.3 | Java binding |
| `commit` resolves to an `@Action`. The handler has exactly one value parameter of the type in §13.5.2. A value-parameter action is not referenced by `invoke` | §13.5 | Java binding and signature |
| `invoke` names resolve (at runtime, generic error toast) | §12.2 | Java binding (runtime, not bootstrap) |
| Choice `source` provider id is registered | §13.8.1 | Java binding |
| `source.enum` is an enum class on the classpath, and `values` are its constants | §13.8.2 | Java reflection (`ChoiceSourceValidator` → `EnumChoiceSources.validate`) |
| Option values unique within `source.options` | §13.8.3 | runtime at render (`DefaultChoiceOptionsResolver`); JSON Schema `uniqueItems` compares whole objects, not one property |
| `quiz.correct` ≤ number of options | §10.8 | parser at document load (`ScenarioItemParser`) |
| `validation.minLength ≤ maxLength`, `min ≤ max` | §13.6 | parser at document load (`ScenarioInputParser` / item parsers) |
| `date` `default` / bounds resolve against the runtime clock | §13.6, §13.7 | runtime value |
| Repeated mapping keys | §2.2 | merged before validation (the validator script reports them) |
| Loader limits: 2 MiB, 50 aliases, 50 nesting levels | §2.3 | parser limits |
| Visibility override `__ui.visible.<id>` is a `Boolean` | §7.2.2 | runtime value |
| `in` keys and `details.as` are meaningful to the child; `complete(data)` keys match the child's declared `returns`; `ContextKey` declarations do not conflict | §5.7, §14.5 | Java binding and runtime |
| Overlay keys equal to `target`, `<target>.entities`, `__ui.*` are dropped | §4.3.4 | runtime value |
| `error.message` written by a host controller or loader under its own name | §5.10 | the schema only blocks reading the literal key `error.message` in the document |

## 4. Deliberate schema choices

- **Display text is accepted where the spec allows it.** Display text is a string, number, or boolean (§2.5), for example `text: 42`. Non-blank checks apply only where the spec says non-blank.
- **`input.default` for `date`** is a quoted boundary expression or a quoted ISO date (§13.7). For other types, any scalar is accepted.
- **No fragment typing by use site.** A fragment's `body` is validated with body placement rules, even if it is only ever used in a header. Header legality is checked at expansion (§3 table above).