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

package online.digitilius.loom.mcp.authoring;

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.FragmentLoadResult;
import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import online.digitilius.loom.engine.parse.ValidationIssue;
import online.digitilius.loom.engine.parse.ValidationReport;
import online.digitilius.loom.validate.BindingCatalog;
import online.digitilius.loom.validate.BindingCatalogException;
import online.digitilius.loom.validate.DryRun;
import online.digitilius.loom.validate.DryRunException;
import online.digitilius.loom.validate.DryRunReport;
import online.digitilius.loom.validate.ValidationJsonFormat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Authoring validation that reuses {@link ScenarioDocuments}, L3 {@link BindingCatalog}, and
 * L4 {@link DryRun}. JSON objects match the facade or the CLI envelope.
 */
final class AuthoringValidation {

    private static final String SCENARIO_FILE_PREFIX = "scenario-";
    private static final String BINDINGS_CHECKED = "checked";
    private static final String BINDINGS_SKIPPED = "skipped";

    private final AuthoringRoot root;

    AuthoringValidation(AuthoringRoot root) {
        this.root = root;
    }

    Map<String, Object> validateYaml(String yaml, String source, String fragmentsYaml) {
        AuthoringLimits.requireDocumentSize("yaml", yaml);
        if (fragmentsYaml != null) {
            AuthoringLimits.requireDocumentSize("fragmentsYaml", fragmentsYaml);
        }
        String label = source == null || source.isBlank() ? "<string>" : source;
        FragmentRegistry registry = null;
        List<ValidationIssue> issues = new ArrayList<>();
        if (fragmentsYaml != null) {
            FragmentLoadResult loaded = ScenarioDocuments.loadFragmentsYaml("<fragments>", fragmentsYaml);
            registry = loaded.registry();
            issues.addAll(loaded.report().issues());
        }
        issues.addAll(ScenarioDocuments.validateYaml(label, yaml, registry).issues());
        return ValidationJsonFormat.reportMap(ValidationReport.of(issues));
    }

    Map<String, Object> validateFiles(List<String> scenarios, String fragments, String bindings, String level) {
        if (scenarios == null || scenarios.isEmpty()) {
            throw AuthoringException.toolError("scenarios must contain at least one path");
        }
        List<Path> scenarioPaths = new ArrayList<>();
        for (String scenario : scenarios) {
            scenarioPaths.add(root.resolve(scenario));
        }
        Path fragmentsPath = fragments == null || fragments.isBlank() ? null : root.resolve(fragments);
        Path bindingsPath = bindings == null || bindings.isBlank() ? null : root.resolve(bindings);
        FileBudget budget = new FileBudget();
        accountPaths(scenarioPaths, fragmentsPath, bindingsPath, budget);

        String resolvedLevel = resolveLevel(level, scenarioPaths, bindingsPath);
        boolean setMode = "set".equals(resolvedLevel) || "bindings".equals(resolvedLevel);
        ValidationReport documents = validateDocuments(scenarioPaths, fragmentsPath, setMode);
        if (bindingsPath == null) {
            return ValidationJsonFormat.reportMap(documents);
        }
        BindingCatalog catalog = loadCatalog(bindingsPath);
        List<ValidationIssue> issues = new ArrayList<>(documents.issues());
        issues.addAll(checkBindings(scenarioPaths, fragmentsPath, catalog));
        ValidationReport report = ValidationReport.of(issues);
        return ValidationJsonFormat.envelopeMap(report, resolvedLevel, BINDINGS_CHECKED, null);
    }

    Map<String, Object> dryRun(String scenariosDir, String fragmentsDir, String fromStep, Integer depth) {
        if (scenariosDir == null || scenariosDir.isBlank()) {
            throw AuthoringException.toolError("scenariosDir is required");
        }
        Path scenariosPath = root.resolve(scenariosDir);
        Path fragmentsPath = fragmentsDir == null || fragmentsDir.isBlank() ? null : root.resolve(fragmentsDir);
        FileBudget budget = new FileBudget();
        accountPaths(List.of(scenariosPath), fragmentsPath, null, budget);

        boolean setMode = Files.isDirectory(scenariosPath);
        ValidationReport documents = validateDocuments(List.of(scenariosPath), fragmentsPath, setMode);
        DryRunReport dryRun = null;
        if (documents.ok()) {
            int hopLimit = depth == null ? DryRun.DEFAULT_DEPTH : depth;
            try {
                dryRun = DryRun.run(loadDefinitions(List.of(scenariosPath), fragmentsPath), fromStep, hopLimit);
            } catch (DryRunException | IOException ex) {
                throw AuthoringException.toolError(ex.getMessage());
            }
        }
        String level = setMode ? "set" : "document";
        return ValidationJsonFormat.envelopeMap(documents, level, BINDINGS_SKIPPED, dryRun);
    }

    private ValidationReport validateDocuments(List<Path> scenarioPaths, Path fragments, boolean setMode) {
        if (setMode) {
            if (scenarioPaths.size() == 1 && Files.isDirectory(scenarioPaths.get(0))) {
                return ScenarioDocuments.validate(scenarioPaths.get(0), fragments);
            }
            return ScenarioDocuments.validate(scenarioPaths, fragments);
        }
        if (scenarioPaths.size() == 1 && !Files.isDirectory(scenarioPaths.get(0))) {
            return ScenarioDocuments.validate(scenarioPaths.get(0), fragments);
        }
        FragmentRegistry registry = null;
        List<ValidationIssue> issues = new ArrayList<>();
        if (fragments != null) {
            FragmentLoadResult loaded = ScenarioDocuments.loadFragments(fragments);
            registry = loaded.registry();
            issues.addAll(loaded.report().issues());
        }
        for (Path file : expandScenarioFiles(scenarioPaths, issues)) {
            if (!Files.isRegularFile(file)) {
                issues.addAll(ScenarioDocuments.validate(file, null).issues());
                continue;
            }
            try {
                issues.addAll(ScenarioDocuments.validateYaml(
                        file.toString(), Files.readString(file), registry).issues());
            } catch (IOException ex) {
                issues.add(ValidationIssue.error(
                        DiagnosticCode.YAML_SYNTAX,
                        file.toString(),
                        "",
                        "Failed to read scenario " + file + ": " + ex.getMessage(),
                        null));
            }
        }
        return ValidationReport.of(issues);
    }

    private List<ValidationIssue> checkBindings(List<Path> scenarioPaths, Path fragments, BindingCatalog catalog) {
        FragmentRegistry registry = fragments == null
                ? new FragmentRegistry()
                : ScenarioDocuments.loadFragments(fragments).registry();
        ScenarioYamlLoader loader = new ScenarioYamlLoader(registry);
        List<ValidationIssue> issues = new ArrayList<>();
        List<ValidationIssue> ignored = new ArrayList<>();
        for (Path file : expandScenarioFiles(scenarioPaths, ignored)) {
            if (!Files.isRegularFile(file)) {
                continue;
            }
            ScenarioDefinition definition = loadDefinition(loader, file);
            if (definition != null) {
                issues.addAll(catalog.check(file.toString(), definition));
            }
        }
        return issues;
    }

    private List<ScenarioDefinition> loadDefinitions(List<Path> scenarioPaths, Path fragments) throws IOException {
        FragmentRegistry registry = fragments == null
                ? new FragmentRegistry()
                : ScenarioDocuments.loadFragments(fragments).registry();
        ScenarioYamlLoader loader = new ScenarioYamlLoader(registry);
        List<ScenarioDefinition> definitions = new ArrayList<>();
        List<ValidationIssue> ignored = new ArrayList<>();
        for (Path file : expandScenarioFiles(scenarioPaths, ignored)) {
            if (!Files.isRegularFile(file)) {
                continue;
            }
            ScenarioDefinition definition = loadDefinition(loader, file);
            if (definition != null) {
                definitions.add(definition);
            }
        }
        return definitions;
    }

    private static ScenarioDefinition loadDefinition(ScenarioYamlLoader loader, Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return loader.load(in, file.toString());
        } catch (IOException | ScenarioParseException ex) {
            return null;
        }
    }

    private BindingCatalog loadCatalog(Path bindingsPath) {
        try {
            return BindingCatalog.load(bindingsPath);
        } catch (IOException ex) {
            throw AuthoringException.toolError("Cannot read bindings " + bindingsPath + ": " + ex.getMessage());
        } catch (BindingCatalogException ex) {
            throw AuthoringException.toolError(ex.getMessage());
        }
    }

    private String resolveLevel(String level, List<Path> scenarioPaths, Path bindingsPath) {
        if (level != null && !level.isBlank()) {
            String normalized = level.toLowerCase(Locale.ROOT);
            if (!normalized.equals("document") && !normalized.equals("set") && !normalized.equals("bindings")) {
                throw AuthoringException.toolError("Invalid level: " + level);
            }
            if (normalized.equals("bindings") && bindingsPath == null) {
                throw AuthoringException.toolError("level bindings requires bindings");
            }
            return normalized;
        }
        if (bindingsPath != null) {
            return "bindings";
        }
        if (scenarioPaths.size() > 1) {
            return "set";
        }
        return Files.isDirectory(scenarioPaths.get(0)) ? "set" : "document";
    }

    private void accountPaths(List<Path> scenarios, Path fragments, Path bindings, FileBudget budget) {
        List<ValidationIssue> ignored = new ArrayList<>();
        for (Path path : scenarios) {
            if (Files.isDirectory(path)) {
                for (Path file : listScenarioFiles(path, ignored)) {
                    budget.add(root.resolve(file.toString()));
                }
            } else {
                budget.add(path);
            }
        }
        if (fragments != null) {
            if (Files.isDirectory(fragments)) {
                for (Path file : listYamlFiles(fragments)) {
                    budget.add(root.resolve(file.toString()));
                }
            } else {
                budget.add(fragments);
            }
        }
        if (bindings != null) {
            budget.add(bindings);
        }
    }

    private List<Path> expandScenarioFiles(List<Path> scenarioPaths, List<ValidationIssue> issues) {
        List<Path> files = new ArrayList<>();
        for (Path path : scenarioPaths) {
            if (Files.isDirectory(path)) {
                files.addAll(listScenarioFiles(path, issues));
            } else {
                files.add(path);
            }
        }
        return files;
    }

    private List<Path> listScenarioFiles(Path directory, List<ValidationIssue> issues) {
        if (!Files.isDirectory(directory)) {
            issues.add(ValidationIssue.error(
                    DiagnosticCode.YAML_SYNTAX,
                    directory.toString(),
                    "",
                    "Directory not found: " + directory,
                    null));
            return List.of();
        }
        try (var stream = Files.list(directory)) {
            return stream.filter(AuthoringValidation::isScenarioFile)
                    .map(path -> root.resolve(path.toString()))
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

    private List<Path> listYamlFiles(Path directory) {
        try (var stream = Files.list(directory)) {
            return stream.filter(AuthoringValidation::isYamlFile).sorted().toList();
        } catch (IOException ex) {
            throw AuthoringException.toolError("Failed to list directory " + directory + ": " + ex.getMessage());
        }
    }

    private static boolean isScenarioFile(Path path) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        String name = fileName.toString();
        return name.startsWith(SCENARIO_FILE_PREFIX) && isYamlFile(path);
    }

    private static boolean isYamlFile(Path path) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        String name = fileName.toString();
        return name.endsWith(".yaml") || name.endsWith(".yml");
    }

    private static final class FileBudget {
        private int files;
        private long bytes;

        void add(Path path) {
            if (!Files.isRegularFile(path)) {
                return;
            }
            files++;
            if (files > AuthoringLimits.MAX_FILES) {
                throw AuthoringException.inputLimit(
                        "INPUT_LIMIT: more than " + AuthoringLimits.MAX_FILES + " files in one call");
            }
            try {
                bytes += Files.size(path);
            } catch (IOException ex) {
                throw AuthoringException.toolError("Cannot read " + path + ": " + ex.getMessage());
            }
            if (bytes > AuthoringLimits.MAX_TOTAL_BYTES) {
                throw AuthoringException.inputLimit(
                        "INPUT_LIMIT: combined input exceeds " + AuthoringLimits.MAX_TOTAL_BYTES + " bytes");
            }
        }
    }
}
