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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.DiagnosticSeverity;
import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.engine.parse.ValidationIssue;
import online.digitilius.loom.engine.parse.ValidationReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ValidateCliTest {

    private static final Path CORPUS_ROOT = Path.of(
            "..",
            "scenario-engine",
            "src",
            "test",
            "resources",
            "dsl-corpus");
    private static final Path CAFE_SCENARIOS = Path.of(
            "..",
            "examples",
            "cafe",
            "src",
            "main",
            "resources",
            "scenarios");
    private static final Path CAFE_BINDINGS = Path.of(
            "..",
            "examples",
            "cafe",
            "bindings.yaml");
    private static final Path INSTALL_SCRIPT = Path.of(
            "build",
            "install",
            "loom-validate",
            "bin",
            "loom-validate");

    @Test
    void cafeSetModeJsonMatchesFacade() throws IOException {
        assumePathExists(CAFE_SCENARIOS);
        ValidationReport expected = ScenarioDocuments.validate(CAFE_SCENARIOS, null);

        CliResult cli = runCli("--scenarios", CAFE_SCENARIOS.toString(), "--level", "set", "--format", "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).isEqualTo(expected.toJson());
        assertThat(cli.stdout()).doesNotContain("\"bindings\"");
        assertThat(cli.stderr()).isEmpty();
    }

    @Test
    void cafeBindingsCatalogChecksHostNames() {
        assumePathExists(CAFE_SCENARIOS);
        assumePathExists(CAFE_BINDINGS);

        CliResult cli = runCli(
                "--scenarios",
                CAFE_SCENARIOS.toString(),
                "--bindings",
                CAFE_BINDINGS.toString(),
                "--level",
                "bindings",
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stderr()).isEmpty();
        assertThat(cli.stdout()).contains("\"ok\":true");
        assertThat(cli.stdout()).contains("\"level\":\"bindings\"");
        assertThat(cli.stdout()).contains("\"bindings\":\"checked\"");
        assertThat(cli.stdout()).contains("\"dryRun\":null");
        assertThat(cli.stdout()).doesNotContain("BIND_");
    }

    @Test
    void cafeWithoutCatalogDoesNotEmitBindCodes() {
        assumePathExists(CAFE_SCENARIOS);

        CliResult cli = runCli("--scenarios", CAFE_SCENARIOS.toString(), "--level", "set", "--format", "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).doesNotContain("BIND_");
        assertThat(cli.stdout()).doesNotContain("\"bindings\"");
    }

    @Test
    void missingCafeLoadNameReportsBindLoad(@TempDir Path dir) throws IOException {
        assumePathExists(CAFE_SCENARIOS);
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(catalog, """
                scenarios:
                  home:
                    controller: true
                    actions: [refresh]
                    loads: []
                    sources: []
                  catalog:
                    controller: true
                    loads: [cartButton]
                    sources: [menu-categories]
                  items:
                    controller: true
                    loads: [cartButton]
                    sources: [menu-items]
                  item:
                    controller: true
                    actions: [add-line]
                  cart:
                    controller: true
                    actions: [line-inc, line-dec, line-remove, go-checkout, clear-cart]
                    sources: [cart-lines]
                  checkout:
                    controller: true
                    actions: [skip-note, place-order]
                """);

        CliResult cli = runCli(
                "--scenarios",
                CAFE_SCENARIOS.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("BIND_LOAD");
        assertThat(cli.stdout()).contains("/steps/welcome/load");
        assertThat(cli.stdout()).contains("\"bindings\":\"checked\"");
    }

    @ParameterizedTest
    @MethodSource("corpusDocumentCases")
    void corpusDocumentJsonMatchesFacade(Path scenario, Path fragments) {
        ValidationReport expected = ScenarioDocuments.validate(scenario, fragments);

        List<String> args = new ArrayList<>();
        args.add("--scenarios");
        args.add(scenario.toString());
        args.add("--level");
        args.add("document");
        args.add("--format");
        args.add("json");
        if (fragments != null) {
            args.add("--fragments");
            args.add(fragments.toString());
        }

        CliResult cli = runCli(args.toArray(String[]::new));

        assertThat(cli.stdout()).isEqualTo(expected.toJson());
        assertThat(cli.exitCode()).isEqualTo(expected.ok() ? 0 : 1);
    }

    static Stream<Arguments> corpusDocumentCases() throws IOException {
        assumePathExists(CORPUS_ROOT);
        List<Arguments> cases = new ArrayList<>();
        for (String category : List.of("valid", "invalid", "parser-only")) {
            Path dir = CORPUS_ROOT.resolve(category);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(path -> path.toString().endsWith(".yaml") || path.toString().endsWith(".yml"))
                        .sorted()
                        .forEach(path -> cases.add(Arguments.of(path, corpusFragments(path))));
            }
        }
        return cases.stream();
    }

    @Test
    void stdinJsonMatchesFacade() {
        String yaml = """
                id: demo
                start: main
                steps:
                  main:
                    body: []
                """;
        ValidationReport expected = ScenarioDocuments.validateYaml("paste.yaml", yaml);

        CliResult cli = runCliWithInput(yaml, "--stdin", "--source", "paste.yaml", "--format", "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).isEqualTo(expected.toJson());
    }

    @Test
    void stdinMergesFragmentLoadErrors(@TempDir Path dir) throws IOException {
        Path broken = dir.resolve("broken.yaml");
        Files.writeString(broken, "fragments: [");
        String yaml = """
                id: x
                start: main
                steps:
                  main:
                    body: []
                """;
        var loaded = ScenarioDocuments.loadFragments(broken);
        List<ValidationIssue> merged = new ArrayList<>(loaded.report().issues());
        merged.addAll(ScenarioDocuments.validateYaml("<stdin>", yaml, loaded.registry()).issues());
        ValidationReport expected = ValidationReport.of(merged);

        CliResult cli = runCliWithInput(yaml, "--stdin", "--fragments", broken.toString(), "--format", "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).isEqualTo(expected.toJson());
    }

    @Test
    void missingScenariosReturnsUsageError() {
        CliResult cli = runCli();

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stdout()).isEmpty();
        assertThat(cli.stderr()).contains("Missing required option: --scenarios");
        assertThat(cli.stderr()).contains("Usage: loom-validate");
    }

    @Test
    void unknownFlagReturnsUsageError() {
        CliResult cli = runCli("--unknown");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stdout()).isEmpty();
        assertThat(cli.stderr()).contains("Unknown option: --unknown");
    }

    @Test
    void missingBindingsFileReturnsUsageError() {
        CliResult cli = runCli("--bindings", "missing-catalog.yaml", "--scenarios", "x.yaml");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stdout()).isEmpty();
        assertThat(cli.stderr()).contains("Cannot read --bindings");
    }

    @Test
    void cafeDryRunReportsHandlerOnlyCheckoutSteps() {
        assumePathExists(CAFE_SCENARIOS);

        CliResult cli = runCli(
                "--scenarios",
                CAFE_SCENARIOS.toString(),
                "--dry-run",
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stderr()).isEmpty();
        assertThat(cli.stdout()).contains("\"bindings\":\"skipped\"");
        assertThat(cli.stdout()).contains("\"truncated\":false");
        assertThat(cli.stdout()).contains("home.welcome");
        assertThat(cli.stdout()).contains("item.add");
        assertThat(cli.stdout()).contains("checkout.done");
        assertThat(cli.stdout()).contains("\"kind\":\"invoke\"");
        assertThat(cli.stdout()).contains("\"name\":\"refresh\"");
    }

    @Test
    void dryRunDetectsUnreachableStep(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-home.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    body: []
                  orphan:
                    body: []
                """);

        CliResult cli = runCli("--scenarios", file.toString(), "--dry-run", "--format", "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("\"ok\":true");
        assertThat(cli.stdout()).contains("\"unreachable\":[\"home.orphan\"]");
        assertThat(cli.stdout()).doesNotContain("BIND_");
    }

    @Test
    void dryRunDepthTruncates(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-home.yaml");
        Files.writeString(file, """
                id: home
                start: s0
                steps:
                  s0:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: Next
                              action:
                                type: goto
                                step: s1
                  s1:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: Next
                              action:
                                type: goto
                                step: s2
                  s2:
                    body: []
                """);

        CliResult cli = runCli(
                "--scenarios",
                file.toString(),
                "--dry-run",
                "--dry-run-depth",
                "1",
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("\"truncated\":true");
        assertThat(cli.stdout()).contains("home.s0");
        assertThat(cli.stdout()).contains("home.s1");
        assertThat(cli.stdout()).contains("home.s2");
    }

    @Test
    void dryRunFromStep(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-home.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: Go
                              action:
                                type: goto
                                step: live
                  live:
                    body: []
                """);

        CliResult cli = runCli(
                "--scenarios",
                file.toString(),
                "--dry-run",
                "--dry-run-from",
                "live",
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("\"reachable\":[\"home.live\"]");
        assertThat(cli.stdout()).contains("\"unreachable\":[\"home.main\"]");
    }

    @Test
    void dryRunWithBindingsUsesEnvelope() {
        assumePathExists(CAFE_SCENARIOS);
        assumePathExists(CAFE_BINDINGS);

        CliResult cli = runCli(
                "--scenarios",
                CAFE_SCENARIOS.toString(),
                "--bindings",
                CAFE_BINDINGS.toString(),
                "--dry-run",
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("\"bindings\":\"checked\"");
        assertThat(cli.stdout()).contains("\"dryRun\":{");
        assertThat(cli.stdout()).contains("\"reachable\":");
        assertThat(cli.stdout()).doesNotContain("\"dryRun\":null");
    }

    @Test
    void dryRunSkippedWhenDocumentHasErrors(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-bad.yaml");
        Files.writeString(file, """
                id: bad
                start: missing
                steps:
                  main:
                    body: []
                """);

        CliResult cli = runCli("--scenarios", file.toString(), "--dry-run", "--format", "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("REF_START");
        assertThat(cli.stdout()).contains("\"dryRun\":null");
    }

    @Test
    void dryRunTextSummary(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-home.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    body: []
                  orphan:
                    body: []
                """);

        CliResult cli = runCli("--scenarios", file.toString(), "--dry-run", "--format", "text");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("dry-run: reachable 1, unreachable 1, handler-edges 0, truncated false");
        assertThat(cli.stdout()).contains("unreachable: home.orphan");
    }

    @Test
    void dryRunFromWithoutDryRunIsUsageError() {
        CliResult cli = runCli("--scenarios", "x.yaml", "--dry-run-from", "main");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stdout()).isEmpty();
        assertThat(cli.stderr()).contains("--dry-run-from and --dry-run-depth require --dry-run");
    }

    @Test
    void invalidDryRunDepthIsUsageError() {
        CliResult cli = runCli("--scenarios", "x.yaml", "--dry-run", "--dry-run-depth", "nope");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stderr()).contains("Invalid --dry-run-depth");
    }

    @Test
    void missingScenarioFileReturnsValidationErrorNotUsage(@TempDir Path dir) {
        Path missing = dir.resolve("scenario-missing.yaml");

        CliResult cli = runCli("--scenarios", missing.toString(), "--format", "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("YAML_SYNTAX");
    }

    @Test
    void emptyScenarioDirectoryReportsZeroScenariosInText(@TempDir Path dir) throws IOException {
        Files.createDirectories(dir);

        CliResult cli = runCli("--scenarios", dir.toString(), "--level", "set", "--format", "text");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("scenarios: 0");
        assertThat(cli.stdout()).contains("bindings: skipped");
        assertThat(cli.stdout()).contains("ok: true");
    }

    @Test
    void textFormatIncludesIssueLines(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - count: 1
                """);

        CliResult cli = runCli("--scenarios", file.toString(), "--format", "text");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("error ");
        assertThat(cli.stdout()).contains("ok: false");
        assertThat(cli.stdout()).contains("issues: ");
    }

    @Test
    void explicitSetLevelOnSingleFileDiffersFromDocument(@TempDir Path dir) throws IOException {
        Path caller = dir.resolve("scenario-caller.yaml");
        Path child = dir.resolve("scenario-child.yaml");
        Files.writeString(caller, """
                id: caller
                start: main
                steps:
                  main:
                    body: []
                    call:
                      type: scenario
                      id: child
                """);
        Files.writeString(child, """
                id: child
                start: main
                steps:
                  main:
                    body: []
                """);

        CliResult document = runCli("--scenarios", caller.toString(), "--level", "document", "--format", "json");
        CliResult set = runCli("--scenarios", caller.toString(), "--level", "set", "--format", "json");

        assertThat(document.exitCode()).isZero();
        assertThat(set.exitCode()).isEqualTo(1);
        assertThat(document.stdout()).isNotEqualTo(set.stdout());
        assertThat(set.stdout()).contains("REF_SCENARIO");
    }

    @Test
    void documentLevelOnDirectorySkipsSetValidation(@TempDir Path dir) throws IOException {
        Path caller = dir.resolve("scenario-caller.yaml");
        Files.writeString(caller, """
                id: caller
                start: main
                steps:
                  main:
                    body: []
                    call:
                      type: scenario
                      id: missing
                """);
        Files.writeString(dir.resolve("notes.yaml"), "not: scenario");

        CliResult cli = runCli("--scenarios", dir.toString(), "--level", "document", "--format", "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("\"ok\":true");
    }

    @Test
    void invalidFormatAndLevelReturnUsageErrors() {
        assertThat(runCli("--scenarios", "x.yaml", "--format", "xml").exitCode()).isEqualTo(2);
        assertThat(runCli("--scenarios", "x.yaml", "--level", "batch").exitCode()).isEqualTo(2);
        assertThat(runCli("--scenarios").exitCode()).isEqualTo(2);
    }

    @Test
    void cannotCombineStdinWithScenarios() {
        CliResult cli = runCliWithInput("id: a\n", "--stdin", "--scenarios", "x.yaml");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stderr()).contains("Cannot combine --stdin with --scenarios");
    }

    @Test
    void bindingsLevelRequiresCatalog() {
        CliResult cli = runCli("--scenarios", "x.yaml", "--level", "bindings");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stdout()).isEmpty();
        assertThat(cli.stderr()).contains("--level bindings requires --bindings FILE");
    }

    @Test
    void invokeWithoutCatalogNameIsWarning(@TempDir Path dir) throws IOException {
        Path scenario = dir.resolve("scenario-home.yaml");
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(scenario, """
                id: home
                start: welcome
                steps:
                  welcome:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: Refresh
                              action:
                                type: invoke
                                name: refresh
                """);
        Files.writeString(catalog, """
                scenarios:
                  home:
                    controller: true
                    actions: []
                """);

        CliResult cli = runCli(
                "--scenarios",
                scenario.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("BIND_INVOKE_UNDECLARED");
        assertThat(cli.stdout()).contains("\"severity\":\"warning\"");
        assertThat(cli.stdout()).contains("/steps/welcome/actions/0/row/0/button/action/name");
        assertThat(cli.stdout()).contains("\"ok\":true");
    }

    @Test
    void missingControllerReportsBindController(@TempDir Path dir) throws IOException {
        Path scenario = dir.resolve("scenario-home.yaml");
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(scenario, """
                id: home
                start: welcome
                steps:
                  welcome:
                    body: []
                """);
        Files.writeString(catalog, """
                scenarios:
                  other:
                    controller: true
                """);

        CliResult cli = runCli(
                "--scenarios",
                scenario.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("BIND_CONTROLLER");
        assertThat(cli.stdout()).contains("\"pointer\":\"/id\"");
    }

    @Test
    void missingCommitAndSourceReportBindCodes(@TempDir Path dir) throws IOException {
        Path scenario = dir.resolve("scenario-form.yaml");
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(scenario, """
                id: form
                start: ask
                steps:
                  ask:
                    body: []
                    input:
                      type: choice
                      target: picked
                      source: menu
                      commit: save
                """);
        Files.writeString(catalog, """
                scenarios:
                  form:
                    controller: true
                    actions: []
                    commit: []
                    sources: []
                """);

        CliResult cli = runCli(
                "--scenarios",
                scenario.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("BIND_COMMIT");
        assertThat(cli.stdout()).contains("/steps/ask/input/commit");
        assertThat(cli.stdout()).contains("BIND_SOURCE");
        assertThat(cli.stdout()).contains("/steps/ask/input/source");
    }

    @Test
    void catalogStepHandlerAndContextKeyAreChecked(@TempDir Path dir) throws IOException {
        Path scenario = dir.resolve("scenario-home.yaml");
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(scenario, """
                id: home
                start: welcome
                steps:
                  welcome:
                    body:
                      - row:
                          - field:
                              source: cart.count
                              label: Count
                """);
        Files.writeString(catalog, """
                scenarios:
                  home:
                    controller: true
                    stepHandlers: [missing]
                    contextKeys: []
                """);

        CliResult cli = runCli(
                "--scenarios",
                scenario.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "json");

        assertThat(cli.exitCode()).isEqualTo(1);
        assertThat(cli.stdout()).contains("BIND_STEP_HANDLER");
        assertThat(cli.stdout()).contains("BIND_CONTEXT_KEY");
        assertThat(cli.stdout()).contains("/steps/welcome/body/0/row/0/field/source");
    }

    @Test
    void enumSourceIsNotResolvedWithoutClasspath(@TempDir Path dir) throws IOException {
        Path scenario = dir.resolve("scenario-home.yaml");
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(scenario, """
                id: home
                start: welcome
                steps:
                  welcome:
                    body: []
                    input:
                      type: choice
                      target: picked
                      source:
                        enum: com.example.MissingKind
                """);
        Files.writeString(catalog, """
                scenarios:
                  home:
                    controller: true
                    enums: []
                """);

        CliResult cli = runCli(
                "--scenarios",
                scenario.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "json");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).doesNotContain("BIND_SOURCE");
        assertThat(cli.stdout()).contains("\"ok\":true");
    }

    @Test
    void invalidBindingsYamlReturnsUsageError(@TempDir Path dir) throws IOException {
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(catalog, "scenarios: []\n");

        CliResult cli = runCli(
                "--scenarios",
                dir.resolve("scenario-home.yaml").toString(),
                "--bindings",
                catalog.toString());

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stdout()).isEmpty();
        assertThat(cli.stderr()).contains("scenarios must be a mapping");
    }

    @Test
    void textFormatReportsBindingsChecked(@TempDir Path dir) throws IOException {
        Path scenario = dir.resolve("scenario-home.yaml");
        Path catalog = dir.resolve("bindings.yaml");
        Files.writeString(scenario, """
                id: home
                start: welcome
                steps:
                  welcome:
                    body: []
                """);
        Files.writeString(catalog, """
                scenarios:
                  home:
                    controller: true
                """);

        CliResult cli = runCli(
                "--scenarios",
                scenario.toString(),
                "--bindings",
                catalog.toString(),
                "--format",
                "text");

        assertThat(cli.exitCode()).isZero();
        assertThat(cli.stdout()).contains("bindings: checked");
        assertThat(cli.stdout()).contains("ok: true");
    }

    @Test
    void classpathFlagIsUnknown() {
        CliResult cli = runCli("--scenarios", "x.yaml", "--classpath", "lib");

        assertThat(cli.exitCode()).isEqualTo(2);
        assertThat(cli.stderr()).contains("Unknown option: --classpath");
    }

    @Test
    void warningsOnlyExitZeroUnlessFailOnWarning() {
        ValidationReport warningsOnly = ValidationReport.of(List.of(new ValidationIssue(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                DiagnosticSeverity.WARNING,
                "x.yaml",
                "/steps",
                "warn",
                "hint")));

        assertThat(ValidateCli.exitCode(warningsOnly, false)).isZero();
        assertThat(ValidateCli.exitCode(warningsOnly, true)).isEqualTo(1);
    }

    @Test
    void installDistLauncherMatchesInProcessCli() throws IOException, InterruptedException {
        assumePathExists(CAFE_SCENARIOS);
        Path script = INSTALL_SCRIPT.toAbsolutePath();
        assumePathExists(script);

        ValidationReport expected = ScenarioDocuments.validate(CAFE_SCENARIOS, null);
        ProcessBuilder builder = new ProcessBuilder(
                script.toString(),
                "--scenarios",
                CAFE_SCENARIOS.toAbsolutePath().toString(),
                "--level",
                "set",
                "--format",
                "json");
        builder.redirectErrorStream(false);
        Process process = builder.start();
        String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = process.waitFor();

        assertThat(code).isZero();
        assertThat(stderr).isEmpty();
        assertThat(stdout).isEqualTo(expected.toJson());
    }

    private static Path corpusFragments(Path scenario) {
        Path meta = Path.of(scenario + ".meta");
        if (!Files.isRegularFile(meta)) {
            return null;
        }
        Properties props = new Properties();
        try (var in = Files.newInputStream(meta)) {
            props.load(in);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read " + meta, ex);
        }
        String fragments = props.getProperty("fragments");
        if (fragments == null || fragments.isBlank()) {
            return null;
        }
        return scenario.getParent().resolve(fragments);
    }

    private static void assumePathExists(Path path) {
        if (!Files.exists(path)) {
            throw new org.opentest4j.TestAbortedException("Missing path: " + path.toAbsolutePath());
        }
    }

    private static CliResult runCli(String... args) {
        return invokeCli(InputStream.nullInputStream(), args);
    }

    private static CliResult runCliWithInput(String yaml, String... args) {
        return invokeCli(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), args);
    }

    private static CliResult invokeCli(InputStream in, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exitCode = ValidateCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8), in);
        return new CliResult(exitCode, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private record CliResult(int exitCode, String stdout, String stderr) {
    }
}