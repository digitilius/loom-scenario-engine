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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Public stable API. Spring-free validation of DSL 2.2 scenario documents.
 *
 * <p>Each call returns a full {@link ValidationReport}: collect-all, sorted by {@code source},
 * then {@code pointer}, then {@code code}, with {@code dsl} {@value ValidationReport#DSL}.
 * Checks cover L0 (YAML syntax, duplicate keys, limits, root), L1 (document shape, closed keys,
 * local references), and L2 (call / scenario / details targets and fragment names inside the
 * given set). Bindings that need Java controllers or a catalog are L3 and are not part of this
 * facade.
 *
 * <p>{@link #validate(Path, Path)} and {@link #validateYaml(String)} treat one document as a
 * single file: {@code REF_SCENARIO} is not reported for an id that is simply outside that
 * document. {@link #validate(List, Path)} treats the given files as the set. A directory
 * {@code Path} is expanded to {@code scenario-*.yaml} / {@code scenario-*.yml} and validated as
 * a set.
 *
 * <p>The facade does not start Spring and does not invoke controllers. Each call creates its own
 * {@link ScenarioYamlLoader}; concurrent calls are safe. {@code fragments == null} means no
 * fragments. {@link #loadFragments(Path)} and {@link #loadFragmentsYaml(String, String)} are the
 * supported ways to build a {@link FragmentRegistry} for
 * {@link #validateYaml(String, String, FragmentRegistry)} or {@link #validate}.
 * {@link ScenarioYamlLoader#load} remains the fail-fast way to obtain a
 * {@link online.digitilius.loom.engine.model.ScenarioDefinition}.
 */
public final class ScenarioDocuments {

    private static final String SCENARIO_FILE_PREFIX = "scenario-";
    private static final String STRING_SOURCE = "<string>";

    private ScenarioDocuments() {
    }

    /**
     * Validates one scenario file, or every {@code scenario-*.yaml} in a directory, against an
     * optional fragments file or directory.
     *
     * @param scenario scenario YAML file or directory of scenario files
     * @param fragments fragment YAML file or directory, or {@code null} when there are none
     * @return collect-all report for the document or set
     */
    public static ValidationReport validate(Path scenario, Path fragments) {
        Objects.requireNonNull(scenario, "scenario");
        if (Files.isDirectory(scenario)) {
            List<ValidationIssue> listingIssues = new ArrayList<>();
            List<Path> files = listScenarioFiles(scenario, listingIssues);
            ValidationReport report = validateDocuments(files, fragments, true);
            if (listingIssues.isEmpty()) {
                return report;
            }
            List<ValidationIssue> merged = new ArrayList<>(listingIssues);
            merged.addAll(report.issues());
            return ValidationReport.of(merged);
        }
        return validateDocuments(List.of(scenario), fragments, false);
    }

    /**
     * Validates the given scenario files as one set. Directories in the list are expanded the
     * same way as {@link #validate(Path, Path)}.
     *
     * @param scenarios scenario YAML files or directories
     * @param fragments fragment YAML file or directory, or {@code null} when there are none
     * @return collect-all report for the set, including L2 call-target checks
     */
    public static ValidationReport validate(List<Path> scenarios, Path fragments) {
        Objects.requireNonNull(scenarios, "scenarios");
        List<Path> files = new ArrayList<>();
        List<ValidationIssue> listingIssues = new ArrayList<>();
        for (Path scenario : scenarios) {
            Objects.requireNonNull(scenario, "scenario");
            if (Files.isDirectory(scenario)) {
                files.addAll(listScenarioFiles(scenario, listingIssues));
            } else {
                files.add(scenario);
            }
        }
        ValidationReport report = validateDocuments(files, fragments, true);
        if (listingIssues.isEmpty()) {
            return report;
        }
        List<ValidationIssue> merged = new ArrayList<>(listingIssues);
        merged.addAll(report.issues());
        return ValidationReport.of(merged);
    }

    /**
     * Validates one YAML document named {@code <string>} with no fragments.
     *
     * @param yaml scenario YAML text
     * @return collect-all report for that document
     */
    public static ValidationReport validateYaml(String yaml) {
        return validateYaml(STRING_SOURCE, yaml, null);
    }

    /**
     * Validates one YAML document with the given source label and no fragments.
     *
     * @param source document label written into every issue
     * @param yaml scenario YAML text
     * @return collect-all report for that document
     */
    public static ValidationReport validateYaml(String source, String yaml) {
        return validateYaml(source, yaml, null);
    }

    /**
     * Validates one YAML document. A single string is not a set, so {@code REF_SCENARIO} is not
     * reported for an id that is outside this document.
     *
     * @param source document label written into every issue; blank uses {@code <string>}
     * @param yaml scenario YAML text
     * @param fragments loaded fragments, or {@code null} when there are none
     * @return collect-all report for that document
     */
    public static ValidationReport validateYaml(String source, String yaml, FragmentRegistry fragments) {
        FragmentRegistry registry = fragments == null ? new FragmentRegistry() : fragments;
        ScenarioYamlLoader loader = new ScenarioYamlLoader(registry);
        ScenarioYamlLoader.ParsedDocument parsed = loader.collectDocumentFromString(yaml, source);
        return parsed.report();
    }

    /**
     * Loads fragment YAML from one file or every {@code *.yaml} / {@code *.yml} in a directory.
     *
     * <p>Uses the same parser as bootstrap and {@link #validate(Path, Path)}. Each fragment file
     * is fail-fast on the first error inside that file; every file in a directory is still
     * attempted. Path or listing failures appear in {@link FragmentLoadResult#report()}.
     *
     * @param fragments fragment YAML file or directory
     * @return loaded registry and collect-all report for fragment sources
     */
    public static FragmentLoadResult loadFragments(Path fragments) {
        Objects.requireNonNull(fragments, "fragments");
        FragmentRegistry registry = new FragmentRegistry();
        List<ValidationIssue> issues = new ArrayList<>();
        loadFragments(registry, fragments, issues);
        return new FragmentLoadResult(registry, ValidationReport.of(issues));
    }

    /**
     * Validates fragment YAML at a path without returning the registry.
     *
     * @param fragments fragment YAML file or directory
     * @return collect-all report for {@code fragments}
     */
    public static ValidationReport validateFragments(Path fragments) {
        return loadFragments(fragments).report();
    }

    /**
     * Loads one fragment YAML document from a string. Does not read the filesystem.
     *
     * @param source document label written into every issue; blank uses {@code <fragments>}
     * @param yaml fragment YAML text
     * @return loaded registry and collect-all report for that fragment source
     */
    public static FragmentLoadResult loadFragmentsYaml(String source, String yaml) {
        String label = source == null || source.isBlank() ? "<fragments>" : source;
        FragmentRegistry registry = new FragmentRegistry();
        List<ValidationIssue> issues = new ArrayList<>();
        String content = yaml == null ? "" : yaml;
        try {
            new FragmentYamlLoader().loadInto(
                    registry,
                    new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)),
                    label);
        } catch (ScenarioParseException ex) {
            addFailure(issues, label, ex);
        }
        return new FragmentLoadResult(registry, ValidationReport.of(issues));
    }

    private static ValidationReport validateDocuments(List<Path> scenarios, Path fragments, boolean set) {
        List<ValidationIssue> issues = new ArrayList<>();
        FragmentRegistry registry = new FragmentRegistry();
        loadFragments(registry, fragments, issues);
        ScenarioYamlLoader loader = new ScenarioYamlLoader(registry);
        List<ScenarioSetValidator.ParsedScenario> parsed = new ArrayList<>();
        for (Path path : scenarios) {
            String source = path.toString();
            if (!Files.isRegularFile(path)) {
                issues.add(ValidationIssue.error(
                        DiagnosticCode.YAML_SYNTAX,
                        source,
                        "",
                        "Scenario file not found: " + path,
                        null));
                continue;
            }
            try (InputStream in = Files.newInputStream(path)) {
                ScenarioYamlLoader.ParsedDocument document = loader.collectDocument(in, source);
                issues.addAll(document.report().issues());
                parsed.add(new ScenarioSetValidator.ParsedScenario(source, document.definition()));
            } catch (IOException ex) {
                issues.add(ValidationIssue.error(
                        DiagnosticCode.YAML_SYNTAX,
                        source,
                        "",
                        "Failed to read scenario " + path + ": " + ex.getMessage(),
                        null));
            }
        }
        if (set) {
            issues.addAll(ScenarioSetValidator.validate(parsed));
        }
        return ValidationReport.of(issues);
    }

    private static void loadFragments(FragmentRegistry registry, Path fragments, List<ValidationIssue> issues) {
        if (fragments == null) {
            return;
        }
        if (Files.isDirectory(fragments)) {
            for (Path file : listYamlFiles(fragments, YamlDirectoryScanner::isYamlFile, issues)) {
                loadFragmentFile(registry, file, issues);
            }
            return;
        }
        if (Files.isRegularFile(fragments)) {
            loadFragmentFile(registry, fragments, issues);
            return;
        }
        issues.add(ValidationIssue.error(
                DiagnosticCode.REF_FRAGMENT,
                fragments.toString(),
                "",
                "Fragments path not found: " + fragments,
                null));
    }

    private static void loadFragmentFile(FragmentRegistry registry, Path path, List<ValidationIssue> issues) {
        try {
            new FragmentYamlLoader().loadInto(registry, path);
        } catch (ScenarioParseException ex) {
            addFailure(issues, path.toString(), ex);
        } catch (IOException ex) {
            issues.add(ValidationIssue.error(
                    DiagnosticCode.YAML_SYNTAX,
                    path.toString(),
                    "",
                    "Failed to load fragment file " + path + ": " + ex.getMessage(),
                    null));
        }
    }

    private static List<Path> listScenarioFiles(Path directory, List<ValidationIssue> issues) {
        return listYamlFiles(
                directory,
                name -> name.startsWith(SCENARIO_FILE_PREFIX) && YamlDirectoryScanner.isYamlFile(name),
                issues);
    }

    private static List<Path> listYamlFiles(
            Path directory,
            Predicate<String> nameFilter,
            List<ValidationIssue> issues
    ) {
        if (!Files.isDirectory(directory)) {
            issues.add(ValidationIssue.error(
                    DiagnosticCode.YAML_SYNTAX,
                    directory.toString(),
                    "",
                    "Directory not found: " + directory,
                    null));
            return List.of();
        }
        try (Stream<Path> paths = Files.list(directory)) {
            return paths.filter(path -> {
                        Path fileName = path.getFileName();
                        return fileName != null && nameFilter.test(fileName.toString());
                    })
                    .sorted()
                    .toList();
        } catch (IOException ex) {
            issues.add(ValidationIssue.error(
                    DiagnosticCode.YAML_SYNTAX,
                    directory.toString(),
                    "",
                    "Failed to list directory " + directory + ": " + ex.getMessage(),
                    null));
            return List.of();
        }
    }

    private static void addFailure(List<ValidationIssue> issues, String source, ScenarioParseException failure) {
        ValidationIssue issue = failure.getIssue();
        if (issue != null) {
            issues.add(issue);
            return;
        }
        issues.add(ValidationIssue.error(
                DiagnosticCode.YAML_SYNTAX,
                source,
                "",
                failure.getMessage(),
                null));
    }
}
