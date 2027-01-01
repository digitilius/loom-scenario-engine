/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.engine.parse;

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioDocumentsTest {

    private static final String VALID = """
            id: demo
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: Hello
            """;

    private static final String THREE_ERRORS = """
            id: demo
            start: missingStart
            steps:
              main:
                body: []
                next: missingNext
                unknownField: true
            """;

    private static final String CALLS_CHILD = """
            id: caller
            start: main
            steps:
              main:
                body: []
                call:
                  type: scenario
                  id: child
            """;

    private static final String CHILD = """
            id: child
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: Child
            """;

    private static final String ACTION_TO_CHILD = """
            id: home
            start: main
            steps:
              main:
                body: []
                actions:
                  - row:
                      - button:
                          text: Open
                          action:
                            type: scenario
                            id: child
            """;

    private static final String DETAILS_TO_CHILD = """
            id: chooser
            start: list
            steps:
              list:
                body: []
                input:
                  type: choice
                  target: item.id
                  source:
                    options:
                      - value: a
                        text: A
                  details:
                    scenario: child
            """;

    @Test
    void validateYamlReturnsASuccessfulReportWithoutSpring() {
        ValidationReport report = ScenarioDocuments.validateYaml(VALID);

        assertTrue(report.ok());
        assertEquals(ValidationReport.DSL, report.dsl());
        assertEquals(List.of(), report.issues());
    }

    @Test
    void validateYamlCollectsIndependentIssuesInReportOrder() {
        ValidationReport report = ScenarioDocuments.validateYaml("home.yaml", THREE_ERRORS);

        assertFalse(report.ok());
        assertEquals("2.2", report.dsl());
        assertEquals(3, report.issues().size(), report.issues().toString());
        assertEquals(
                List.of(DiagnosticCode.REF_START, DiagnosticCode.YAML_UNKNOWN_FIELD, DiagnosticCode.REF_STEP),
                report.issues().stream().map(ValidationIssue::code).toList());
        assertEquals(List.of("", "/steps/main", "/steps/main/next"),
                report.issues().stream().map(ValidationIssue::pointer).toList());
        for (ValidationIssue issue : report.issues()) {
            assertEquals("home.yaml", issue.source());
            assertEquals(DiagnosticSeverity.ERROR, issue.severity());
        }
    }

    @Test
    void singleDocumentDoesNotReportForeignScenarioIds() {
        ValidationReport yaml = ScenarioDocuments.validateYaml("caller.yaml", CALLS_CHILD);
        assertTrue(yaml.ok(), yaml.issues().toString());

        ValidationReport action = ScenarioDocuments.validateYaml(ACTION_TO_CHILD);
        assertTrue(action.ok(), action.issues().toString());

        ValidationReport details = ScenarioDocuments.validateYaml(DETAILS_TO_CHILD);
        assertTrue(details.ok(), details.issues().toString());
    }

    @Test
    void setValidationReportsUnknownCallScenarioAndDetailsTargets(@TempDir Path dir) throws IOException {
        Path caller = write(dir, "scenario-caller.yaml", CALLS_CHILD);
        Path home = write(dir, "scenario-home.yaml", ACTION_TO_CHILD);
        Path chooser = write(dir, "scenario-chooser.yaml", DETAILS_TO_CHILD);

        ValidationReport report = ScenarioDocuments.validate(List.of(caller, home, chooser), null);

        assertFalse(report.ok());
        assertEquals(3, report.issues().size(), report.issues().toString());
        assertTrue(report.issues().stream().allMatch(issue -> issue.code() == DiagnosticCode.REF_SCENARIO));
        assertEquals(
                List.of(caller.toString(), chooser.toString(), home.toString()),
                report.issues().stream().map(ValidationIssue::source).toList());
    }

    @Test
    void setValidationAcceptsTargetsInsideThePassedFiles(@TempDir Path dir) throws IOException {
        Path caller = write(dir, "scenario-caller.yaml", CALLS_CHILD);
        Path child = write(dir, "scenario-child.yaml", CHILD);

        ValidationReport report = ScenarioDocuments.validate(List.of(caller, child), null);

        assertTrue(report.ok(), report.issues().toString());
    }

    @Test
    void listOfOneFileStillChecksCallTargets(@TempDir Path dir) throws IOException {
        Path caller = write(dir, "scenario-caller.yaml", CALLS_CHILD);

        ValidationReport report = ScenarioDocuments.validate(List.of(caller), null);

        assertFalse(report.ok());
        assertEquals(DiagnosticCode.REF_SCENARIO, report.issues().get(0).code());
        assertEquals("/steps/main/call/id", report.issues().get(0).pointer());
    }

    @Test
    void validatePathReadsAFileAndUsesThePathAsSource(@TempDir Path dir) throws IOException {
        Path file = write(dir, "scenario-demo.yaml", VALID);

        ValidationReport report = ScenarioDocuments.validate(file, null);

        assertTrue(report.ok(), report.issues().toString());
    }

    @Test
    void validateDirectoryTreatsScenarioFilesAsASet(@TempDir Path dir) throws IOException {
        write(dir, "scenario-caller.yaml", CALLS_CHILD);
        write(dir, "notes.yaml", VALID);

        ValidationReport missing = ScenarioDocuments.validate(dir, null);
        assertFalse(missing.ok());
        assertEquals(DiagnosticCode.REF_SCENARIO, missing.issues().get(0).code());

        write(dir, "scenario-child.yaml", CHILD);
        ValidationReport complete = ScenarioDocuments.validate(dir, null);
        assertTrue(complete.ok(), complete.issues().toString());
    }

    @Test
    void missingScenarioFileIsReported(@TempDir Path dir) {
        Path missing = dir.resolve("scenario-missing.yaml");

        ValidationReport report = ScenarioDocuments.validate(missing, null);

        assertFalse(report.ok());
        assertEquals(DiagnosticCode.YAML_SYNTAX, report.issues().get(0).code());
        assertTrue(report.issues().get(0).message().contains("not found"), report.issues().toString());
    }

    @Test
    void fragmentsDirectoryResolvesFragmentNames(@TempDir Path dir) throws IOException {
        Path fragments = dir.resolve("fragments");
        Files.createDirectories(fragments);
        Files.writeString(fragments.resolve("nav.fragment.yaml"), """
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);
        Path scenario = write(dir, "scenario-nav.yaml", """
                id: with-nav
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - fragment:
                          name: nav.cancel
                """);

        ValidationReport ok = ScenarioDocuments.validate(scenario, fragments);
        assertTrue(ok.ok(), ok.issues().toString());

        ValidationReport missing = ScenarioDocuments.validate(scenario, dir.resolve("no-fragments"));
        assertFalse(missing.ok());
        assertEquals(DiagnosticCode.REF_FRAGMENT, missing.issues().get(0).code());
    }

    @Test
    void validateYamlUsesThePassedFragmentRegistry() throws IOException {
        Path fragment = Path.of("src", "test", "resources", "dsl-corpus", "valid", "nav.fragment.yaml");
        FragmentLoadResult loaded = ScenarioDocuments.loadFragments(fragment);
        assertTrue(loaded.report().ok(), loaded.report().issues().toString());
        String yaml = Files.readString(Path.of("src", "test", "resources", "dsl-corpus", "valid", "scenario-with-fragment.yaml"));

        ValidationReport withFragments = ScenarioDocuments.validateYaml("nav.yaml", yaml, loaded.registry());
        assertTrue(withFragments.ok(), withFragments.issues().toString());

        ValidationReport without = ScenarioDocuments.validateYaml("nav.yaml", yaml, null);
        assertFalse(without.ok());
        assertEquals(DiagnosticCode.REF_FRAGMENT, without.issues().get(0).code());
    }

    @Test
    void loadFragmentsFromFileRegistersNames(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("nav.fragment.yaml");
        Files.writeString(file, """
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);

        FragmentLoadResult result = ScenarioDocuments.loadFragments(file);

        assertTrue(result.report().ok(), result.report().issues().toString());
        assertTrue(result.registry().find("nav.cancel").isPresent());
        assertEquals(result.report(), ScenarioDocuments.validateFragments(file));
    }

    @Test
    void loadFragmentsYamlRegistersNamesWithoutReadingDisk() {
        FragmentLoadResult result = ScenarioDocuments.loadFragmentsYaml("inline.fragment.yaml", """
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);

        assertTrue(result.report().ok(), result.report().issues().toString());
        assertTrue(result.registry().find("nav.cancel").isPresent());
    }

    @Test
    void loadFragmentsYamlReportsParseFailures() {
        FragmentLoadResult result = ScenarioDocuments.loadFragmentsYaml("broken.fragment.yaml", "fragments: []");

        assertFalse(result.report().ok());
        assertEquals("broken.fragment.yaml", result.report().issues().get(0).source());
    }

    @Test
    void loadFragmentsFromDirectoryLoadsEveryYamlFile(@TempDir Path dir) throws IOException {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("a.yaml"), """
                fragments:
                  frag.a:
                    body:
                      - row:
                          - text: A
                """);
        Files.writeString(dir.resolve("b.yml"), """
                fragments:
                  frag.b:
                    body:
                      - row:
                          - text: B
                """);
        Files.writeString(dir.resolve("notes.txt"), "skip");

        FragmentLoadResult result = ScenarioDocuments.loadFragments(dir);

        assertTrue(result.report().ok(), result.report().issues().toString());
        assertTrue(result.registry().find("frag.a").isPresent());
        assertTrue(result.registry().find("frag.b").isPresent());
    }

    @Test
    void loadFragmentsReportsBrokenFileAndSkipsRegistration(@TempDir Path dir) throws IOException {
        Path broken = dir.resolve("broken.yaml");
        Files.writeString(broken, "fragments: [");

        FragmentLoadResult result = ScenarioDocuments.loadFragments(broken);

        assertFalse(result.report().ok());
        assertEquals(DiagnosticCode.YAML_SYNTAX, result.report().issues().get(0).code());
        assertEquals(broken.toString(), result.report().issues().get(0).source());
        assertTrue(result.registry().isEmpty());
    }

    @Test
    void loadFragmentsCollectsIssuesFromMultipleBrokenFiles(@TempDir Path dir) throws IOException {
        Path first = dir.resolve("first.yaml");
        Path second = dir.resolve("second.yaml");
        Files.writeString(first, "fragments: [");
        Files.writeString(second, "not: mapping");

        FragmentLoadResult result = ScenarioDocuments.loadFragments(dir);

        assertFalse(result.report().ok());
        assertEquals(2, result.report().issues().size(), result.report().issues().toString());
        assertEquals(List.of(first.toString(), second.toString()),
                result.report().issues().stream().map(ValidationIssue::source).toList());
    }

    @Test
    void loadFragmentsMissingPathIsReported(@TempDir Path dir) {
        Path missing = dir.resolve("no-such-fragments");

        FragmentLoadResult result = ScenarioDocuments.loadFragments(missing);

        assertFalse(result.report().ok());
        assertEquals(DiagnosticCode.REF_FRAGMENT, result.report().issues().get(0).code());
    }

    @Test
    void brokenFragmentFileIsCollectedWithTheScenario(@TempDir Path dir) throws IOException {
        Path fragments = dir.resolve("fragments");
        Files.createDirectories(fragments);
        Files.writeString(fragments.resolve("broken.yaml"), "fragments: [");
        Path scenario = write(dir, "scenario-demo.yaml", VALID);

        ValidationReport report = ScenarioDocuments.validate(scenario, fragments);

        assertFalse(report.ok());
        assertEquals(DiagnosticCode.YAML_SYNTAX, report.issues().get(0).code());
        assertTrue(report.issues().get(0).source().endsWith("broken.yaml"), report.issues().toString());
    }

    @Test
    void duplicateScenarioIdsInASetAreReported(@TempDir Path dir) throws IOException {
        Path first = write(dir, "scenario-a.yaml", VALID);
        Path second = write(dir, "scenario-b.yaml", VALID);

        ValidationReport report = ScenarioDocuments.validate(List.of(first, second), null);

        assertFalse(report.ok());
        assertEquals(DiagnosticCode.REF_SCENARIO, report.issues().get(0).code());
        assertTrue(report.issues().get(0).message().contains("Duplicate scenario id"), report.issues().toString());
    }

    @Test
    void loadBindingsAreNotInventedWithoutJavaClasses() {
        ValidationReport report = ScenarioDocuments.validateYaml("""
                id: demo
                start: main
                steps:
                  main:
                    load: wishesList
                    body: []
                """);

        assertTrue(report.ok(), report.issues().toString());
        assertTrue(report.issues().stream().noneMatch(issue -> issue.code().name().startsWith("BIND_")));
    }

    @Test
    void reportJsonUsesTheDocumentedShape() throws Exception {
        ValidationReport report = ScenarioDocuments.validateYaml("home.yaml", THREE_ERRORS);
        JsonNode json = JsonMapper.builder().build().readTree(report.toJson());

        assertFalse(json.get("ok").asBoolean());
        assertEquals("2.2", json.get("dsl").asString());
        assertEquals(3, json.get("issues").size());
        JsonNode first = json.get("issues").get(0);
        assertEquals("REF_START", first.get("code").asString());
        assertEquals("error", first.get("severity").asString());
        assertEquals("home.yaml", first.get("source").asString());
        assertEquals("", first.get("pointer").asString());
        assertFalse(first.get("message").asString().isBlank());
        assertFalse(first.get("hint").asString().isBlank());
        assertTrue(ValidationReport.success().toJson().contains("\"ok\":true"));
    }

    @Test
    void cafeDocumentsValidateAsASet() {
        Path scenarios = Path.of("..", "examples", "cafe", "src", "main", "resources", "scenarios");
        ValidationReport report = ScenarioDocuments.validate(scenarios, null);
        assertTrue(report.ok(), report.issues().toString());
    }

    @Test
    void concurrentCallsDoNotShareLoaderState() throws Exception {
        int threads = 8;
        int iterations = 40;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> tasks = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                boolean invalid = i % 2 == 0;
                tasks.add(executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    for (int n = 0; n < iterations; n++) {
                        ValidationReport report = invalid
                                ? ScenarioDocuments.validateYaml("bad.yaml", THREE_ERRORS)
                                : ScenarioDocuments.validateYaml("good.yaml", VALID);
                        if (invalid) {
                            if (report.ok() || report.issues().size() != 3) {
                                return false;
                            }
                            if (!"bad.yaml".equals(report.issues().get(0).source())) {
                                return false;
                            }
                        } else if (!report.ok() || !report.issues().isEmpty()) {
                            return false;
                        }
                    }
                    return true;
                }));
            }
            start.countDown();
            for (Future<Boolean> task : tasks) {
                assertTrue(task.get(30, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static Path write(Path dir, String name, String yaml) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, yaml);
        return file;
    }
}
