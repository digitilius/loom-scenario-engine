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

# Loom Scenario Engine

YAML Scenario DSL 2.2 and runtime. Channel-agnostic: adapters (Telegram, CLI, …) consume `RenderModel` via the adapter kit (`ScreenView`) and feed `InputEvent`.

Source: <https://github.com/digitilius/loom-scenario-engine>.

## Artifacts

| Maven | Role |
|-------|------|
| `online.digitilius.loom:scenario-engine` | Core: parser, engine, annotations, registries, adapter kit |
| `online.digitilius.loom:scenario-engine-starter` | Spring Boot auto-configuration |
| `online.digitilius.loom:scenario-engine-max` | Max messenger adapter library (experimental, pre-1.0) |
| `online.digitilius.loom:scenario-engine-max-starter` | Max messenger Spring Boot auto-configuration (experimental, pre-1.0) |
| `scenario-engine-validate` (in tree) | `loom-validate` CLI for DSL 2.2 YAML (experimental; not in Maven Central 0.2.0) |
| `scenario-engine-mcp` (in tree) | MCP stdio: `loom-mcp-authoring` and runtime embedding API (experimental; not in Maven Central 0.2.0) |

Java packages live under `online.digitilius.loom`. Release versions are immutable and match Git tags without the `v` prefix.

## Requirements

- JDK 21
- Gradle 9.5.1 (wrapper included)
- Spring Boot 4.1.4 / Spring Framework 7.0.12 (compatibility floor for `scenario-engine-starter` and `scenario-engine-max-starter`)
- Jackson 3.1.9 (`tools.jackson.core:jackson-databind`; `com.fasterxml.jackson.annotation` on models)

## Local use from a sibling project

Two separate ways; pick one.

### Composite build

The consumer builds the engine from source on every build, so a change here is visible immediately and nothing has to be published. This is what [examples/quickstart](examples/quickstart/settings.gradle) uses.

```gradle
// settings.gradle of the consumer
includeBuild '../loom-scenario-engine'
```

```gradle
dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter'
}
```

The dependency is written without a version: Gradle substitutes it with the included build. Do not run `publishToMavenLocal` for this — the local Maven cache plays no part.

For Max messenger hosts, add the experimental Max starter (see [examples/cafe](examples/cafe/README.md)):

```gradle
dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter'
    implementation 'online.digitilius.loom:scenario-engine-max-starter'
}
```

### Local Maven cache

Use this when the consumer must not build the engine from source — a separate IDE project, a Maven consumer, or a build that resolves dependencies offline. Publish first:

```bash
./gradlew publishToMavenLocal
```

Then declare `mavenLocal()` and the published version explicitly:

```gradle
repositories {
    mavenLocal()
}

dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter:VERSION'
}
```

A version-less `implementation` line resolves only inside a composite build. Outside one — local Maven cache, Maven Central, GitHub Packages — the coordinates must name a version that has actually been published.

## Maven Central

```gradle
repositories {
    mavenCentral()
}

dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter:VERSION'
}
```

Maven:

```xml
<dependency>
    <groupId>online.digitilius.loom</groupId>
    <artifactId>scenario-engine-starter</artifactId>
    <version>VERSION</version>
</dependency>
```

Release tags must match `vX.Y.Z`. The GitHub Actions release workflow derives the Maven version from the tag, signs every publication, and uploads them to the Central Publisher Portal.

See [RELEASE.md](RELEASE.md) for the release checklist.

## Validate scenario YAML

`loom-validate` checks DSL 2.2 documents without starting Spring. Build with
`./gradlew :scenario-engine-validate:installDist`, then run
`scenario-engine-validate/build/install/loom-validate/bin/loom-validate`.
JSON for L0–L2 matches `ValidationReport.toJson()`; L3 bindings and L4
dry-run use the extended envelope described in
[Validate scenario YAML](docs/validate.md).

The same authoring checks are available as MCP tools on `loom-mcp-authoring`
(build `./gradlew :scenario-engine-mcp:installDist`). See
[MCP stdio servers](docs/mcp.md) and the [agent skill](docs/spec/agent-skill/SKILL.md).

## GitHub Packages (optional)

Private Maven repo: `https://maven.pkg.github.com/digitilius/loom-scenario-engine`.

```gradle
repositories {
    maven {
        url = uri('https://maven.pkg.github.com/digitilius/loom-scenario-engine')
        credentials {
            username = project.findProperty('gpr.user') ?: System.getenv('GITHUB_ACTOR')
            password = project.findProperty('gpr.key') ?: System.getenv('GITHUB_TOKEN')
        }
    }
}

dependencies {
    implementation 'online.digitilius.loom:scenario-engine-starter:VERSION'
}
```

Token needs `read:packages`. Publish explicitly:

```bash
./gradlew publishAllPublicationsToGitHubPackagesRepository
```

## Documentation

- [Getting started](docs/getting-started.md)
- [Scenario DSL reference](docs/scenario-dsl.md)
- [Controllers](docs/controllers.md)
- [Adapter kit](docs/adapter-kit.md)
- [Configuration](docs/configuration.md)
- [Feedback](docs/feedback.md)
- [Architecture](docs/architecture.md)
- [Validate scenario YAML](docs/validate.md)
- [MCP stdio servers](docs/mcp.md)
- [Agent skill (DSL 2.2)](docs/spec/agent-skill/SKILL.md)
- [API stability](docs/api-stability.md)
- [Agents design](docs/design/agents.md)
- [Runnable Spring Boot CLI quickstart](examples/quickstart/README.md)
- [Cafe demo (CLI, Telegram, and Max)](examples/cafe/README.md) — in-tree composite host
- [Changelog](CHANGELOG.md)

## Tests

```bash
./gradlew test
```

[.github/workflows/ci.yml](.github/workflows/ci.yml) runs on every pull request and on every push to `main`: documentation link check, `build`, `javadoc`, `jacocoTestReport`, `jacocoTestCoverageVerification` (instruction and branch floors on `:scenario-engine`, `:scenario-engine-max`, and `:scenario-engine-validate`), and `spotbugsMain` for the in-tree modules, then a build of the quickstart and cafe examples. Test, coverage, and SpotBugs reports are uploaded as artifacts.

## License

Copyright 2026 Stanislav Makarov <digitilius.admin@gmail.com>.

Licensed under the [Apache License, Version 2.0](LICENSE).
