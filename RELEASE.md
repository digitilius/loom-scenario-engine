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

# Maven Central release checklist

## One-time setup

- Verify the `online.digitilius` namespace at <https://central.sonatype.com>.
- Create a Central Portal user token.
- Create and publish the public PGP key used for signing.
- Add these GitHub Actions secrets:
  - `MAVEN_CENTRAL_USERNAME`
  - `MAVEN_CENTRAL_PASSWORD`
  - `SIGNING_KEY`
  - `SIGNING_PASSWORD`

Never commit tokens or private signing material.

## Release candidate

1. Choose an unpublished semantic version `X.Y.Z`.
2. Confirm the working tree contains only intended release changes.
3. Run the tests, static analysis, and Javadoc:

   ```bash
   ./gradlew check javadoc spotbugsMain
   ./gradlew jacocoTestReport jacocoTestCoverageVerification
   ```

   The `CI` workflow runs `build`, `javadoc`, JaCoCo, and SpotBugs on every pull
   request and on `main`, and the `Publish to Maven Central` workflow runs the
   tests again while validating the release artifacts. Coverage reports land in
   `<module>/build/reports/jacoco/test/`, SpotBugs reports in
   `<module>/build/reports/spotbugs/`. SpotBugs is configured with
   `ignoreFailures = false`, and `:scenario-engine` and `:scenario-engine-max`
   wire JaCoCo coverage verification into `check`.

4. Verify the public documentation:
   - the DSL version in `docs/scenario-dsl.md` has been raised, and its version
     history extended, if the release changes accepted YAML, a default, or
     stable runtime semantics — the DSL is versioned independently of the
     artifact version;
   - `CHANGELOG.md` contains the release and any migration notes;
   - relative documentation links resolve;
   - public snippets use public API;
   - no guide links to consumer-only repositories.

5. Compile the standalone quickstart through composite substitution:

   ```bash
   ./gradlew -p examples/quickstart compileJava
   ```

   Do not publish to Maven local first. Confirm root projects and Central
   aggregation contain all four modules from `settings.gradle` (`scenario-engine`,
   `scenario-engine-starter`, `scenario-engine-max`,
   `scenario-engine-max-starter`):

   ```bash
   ./gradlew projects
   ./gradlew publishAggregationToCentralPortal --dry-run
   ```

6. Generate and inspect the release POM for each published module:

   ```bash
   ./gradlew generatePomFileForJavaMavenPublication -PreleaseVersion=X.Y.Z
   ```

   The task runs on every subproject that applies `maven-publish`.

7. Build the main, sources, and Javadoc JARs and publish the development version locally:

   ```bash
   ./gradlew jar sourcesJar javadocJar publishToMavenLocal
   ```

   To verify release signatures locally, expose `SIGNING_KEY` and `SIGNING_PASSWORD` and add
   `-PreleaseVersion=X.Y.Z`.

8. Confirm each module contains:
   - the main JAR;
   - `-sources.jar`;
   - `-javadoc.jar`;
   - a detached `.asc` signature for every release publication file;
   - a POM with name, description, URL, license, developer, and SCM metadata;
   - `META-INF/LICENSE` and `META-INF/NOTICE`.

## Publish

Create and push a tag matching the release version:

```bash
git tag vX.Y.Z
git push origin vX.Y.Z
```

The `Publish to Maven Central` workflow validates the tag, rebuilds the artifacts, signs every publication file, uploads one multi-module deployment, waits for Central validation, and publishes it automatically.

After the workflow succeeds, verify all four artifacts at <https://central.sonatype.com> and through a clean consumer build using `mavenCentral()`.
