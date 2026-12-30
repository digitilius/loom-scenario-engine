# DSL 2.2 parser / JSON Schema parity corpus

Documents in this tree are exercised by `DslSchemaParityTest`. Each YAML file must agree with
`docs/spec/scenario-dsl-2.2.schema.json` on accept or reject, unless it is explicitly exempt.

## Layout

| Directory     | Parser | JSON Schema | Notes |
|---------------|--------|-------------|-------|
| `valid/`      | accept | accept      | DSL 2.2 features and migrated examples |
| `invalid/`    | reject | reject      | Legacy Y1–Y8 rejections and §17 constructs |
| `parser-only/`| reject | may accept  | Checks from `schema-notes.md` §3 |

The test also includes engine test fixtures under `src/test/resources/scenarios/` and
`fragments/`, plus `examples/quickstart` and `examples/cafe` scenario YAML when present.

## Optional sidecar: `*.yaml.meta`

Java properties file beside a corpus document:

```properties
# schema=exempt — schema validation is skipped for disagreement checks (parser-only entries)
schema=exempt
reason=Duplicate keys are rejected by SnakeYAML before JSON Schema runs (schema-notes §3)

# fragments= — sibling fragment document to register before loading a scenario
fragments=nav.fragment.yaml
```

Only `schema=exempt` entries skip the requirement that the schema agrees on reject. A non-empty
`reason` is required for exempt entries.