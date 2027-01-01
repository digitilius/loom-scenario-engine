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

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.DiagnosticSeverity;
import online.digitilius.loom.engine.parse.FragmentLoadResult;
import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.engine.parse.ValidationIssue;
import online.digitilius.loom.engine.parse.ValidationReport;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Entry point for the {@code loom-validate} command-line tool (L0–L2).
 */
public final class ValidateCli {

    private static final int OK_EXIT = 0;
    private static final int VALIDATION_FAILED_EXIT = 1;
    private static final int USAGE_EXIT = 2;

    private static final String DEFAULT_STDIN_SOURCE = "<stdin>";
    private static final String SCENARIO_FILE_PREFIX = "scenario-";

    private ValidateCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        return run(args, System.out, System.err, System.in);
    }

    static int run(String[] args, PrintStream out, PrintStream err, InputStream in) {
        try {
            CliOptions options = CliOptions.parse(args);
            ValidationRun run = validate(options, in);
            if (options.format == OutputFormat.JSON) {
                out.print(run.report().toJson());
            } else {
                out.print(ValidationTextFormat.format(run.report(), run.scenarioCount()));
            }
            return exitCode(run.report(), options.failOnWarning);
        } catch (UsageException ex) {
            err.println(ex.getMessage());
            if (ex.printUsage()) {
                err.print(USAGE_TEXT);
            }
            return USAGE_EXIT;
        } catch (IOException ex) {
            err.println("Failed to read input: " + ex.getMessage());
            return USAGE_EXIT;
        }
    }

    static int exitCode(ValidationReport report, boolean failOnWarning) {
        if (!report.ok()) {
            return VALIDATION_FAILED_EXIT;
        }
        if (failOnWarning && report.issues().stream().anyMatch(issue -> issue.severity() == DiagnosticSeverity.WARNING)) {
            return VALIDATION_FAILED_EXIT;
        }
        return OK_EXIT;
    }

    private static ValidationRun validate(CliOptions options, InputStream in) throws IOException {
        if (options.stdin) {
            String yaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String source = options.source != null ? options.source : DEFAULT_STDIN_SOURCE;
            FragmentRegistry registry = null;
            List<ValidationIssue> merged = new ArrayList<>();
            if (options.fragments != null) {
                FragmentLoadResult loaded = ScenarioDocuments.loadFragments(options.fragments);
                registry = loaded.registry();
                merged.addAll(loaded.report().issues());
            }
            merged.addAll(ScenarioDocuments.validateYaml(source, yaml, registry).issues());
            return new ValidationRun(ValidationReport.of(merged), 1);
        }

        if (options.resolvedSetMode()) {
            ValidationReport report = validateAsSet(options.scenarioPaths, options.fragments);
            return new ValidationRun(report, countSetScenarioFiles(options.scenarioPaths));
        }

        if (options.scenarioPaths.size() == 1 && !Files.isDirectory(options.scenarioPaths.get(0))) {
            ValidationReport report = ScenarioDocuments.validate(options.scenarioPaths.get(0), options.fragments);
            return new ValidationRun(report, Files.isRegularFile(options.scenarioPaths.get(0)) ? 1 : 0);
        }

        FragmentRegistry registry = null;
        List<ValidationIssue> issues = new ArrayList<>();
        if (options.fragments != null) {
            FragmentLoadResult loaded = ScenarioDocuments.loadFragments(options.fragments);
            registry = loaded.registry();
            issues.addAll(loaded.report().issues());
        }
        List<Path> files = expandScenarioFiles(options.scenarioPaths, issues);
        for (Path file : files) {
            if (!Files.isRegularFile(file)) {
                issues.addAll(ScenarioDocuments.validate(file, null).issues());
                continue;
            }
            issues.addAll(ScenarioDocuments.validateYaml(file.toString(), Files.readString(file), registry).issues());
        }
        return new ValidationRun(ValidationReport.of(issues), files.size());
    }

    private static ValidationReport validateAsSet(List<Path> scenarioPaths, Path fragments) {
        if (scenarioPaths.size() == 1 && Files.isDirectory(scenarioPaths.get(0))) {
            return ScenarioDocuments.validate(scenarioPaths.get(0), fragments);
        }
        return ScenarioDocuments.validate(scenarioPaths, fragments);
    }

    private static int countSetScenarioFiles(List<Path> scenarioPaths) {
        int count = 0;
        List<ValidationIssue> ignored = new ArrayList<>();
        for (Path path : scenarioPaths) {
            if (Files.isDirectory(path)) {
                count += listScenarioFilesInDirectory(path, ignored).size();
            } else if (Files.isRegularFile(path)) {
                count++;
            }
        }
        return count;
    }

    private static List<Path> expandScenarioFiles(List<Path> scenarioPaths, List<ValidationIssue> issues) {
        List<Path> files = new ArrayList<>();
        for (Path path : scenarioPaths) {
            if (Files.isDirectory(path)) {
                files.addAll(listScenarioFilesInDirectory(path, issues));
            } else {
                files.add(path);
            }
        }
        return files;
    }

    private static List<Path> listScenarioFilesInDirectory(Path directory, List<ValidationIssue> issues) {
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
            return stream.filter(ValidateCli::isScenarioFile).sorted().toList();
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

    private static boolean isScenarioFile(Path path) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        String name = fileName.toString();
        return name.startsWith(SCENARIO_FILE_PREFIX) && (name.endsWith(".yaml") || name.endsWith(".yml"));
    }

    private record ValidationRun(ValidationReport report, int scenarioCount) {
    }

    enum OutputFormat {
        JSON,
        TEXT
    }

    enum ValidationLevel {
        DOCUMENT,
        SET
    }

    static final class CliOptions {
        final List<Path> scenarioPaths;
        final Path fragments;
        final ValidationLevel level;
        final OutputFormat format;
        final boolean failOnWarning;
        final boolean stdin;
        final String source;

        private CliOptions(
                List<Path> scenarioPaths,
                Path fragments,
                ValidationLevel level,
                OutputFormat format,
                boolean failOnWarning,
                boolean stdin,
                String source
        ) {
            this.scenarioPaths = List.copyOf(scenarioPaths);
            this.fragments = fragments;
            this.level = level;
            this.format = format;
            this.failOnWarning = failOnWarning;
            this.stdin = stdin;
            this.source = source;
        }

        boolean resolvedSetMode() {
            if (level != null) {
                return level == ValidationLevel.SET;
            }
            if (stdin) {
                return false;
            }
            if (scenarioPaths.size() > 1) {
                return true;
            }
            return Files.isDirectory(scenarioPaths.get(0));
        }

        static CliOptions parse(String[] args) {
            List<String> scenarioValues = new ArrayList<>();
            Path fragments = null;
            ValidationLevel level = null;
            OutputFormat format = OutputFormat.JSON;
            boolean failOnWarning = false;
            boolean stdin = false;
            String source = null;

            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--scenarios" -> scenarioValues.add(requireValue(args, ++i, arg));
                    case "--fragments" -> fragments = Path.of(requireValue(args, ++i, arg));
                    case "--level" -> level = parseLevel(requireValue(args, ++i, arg));
                    case "--format" -> format = parseFormat(requireValue(args, ++i, arg));
                    case "--fail-on-warning" -> failOnWarning = true;
                    case "--stdin" -> stdin = true;
                    case "--source" -> source = requireValue(args, ++i, arg);
                    case "--bindings" -> throw new UsageException(
                            "--bindings is not available yet (binding checks arrive in a later release).",
                            true);
                    case "--dry-run", "--dry-run-from", "--dry-run-depth" -> throw new UsageException(
                            "--dry-run is not available yet (dry-run graph checks arrive in a later release).",
                            true);
                    default -> {
                        if (arg.startsWith("-")) {
                            throw new UsageException("Unknown option: " + arg, true);
                        }
                        throw new UsageException("Unexpected argument: " + arg, true);
                    }
                }
            }

            if (!stdin && scenarioValues.isEmpty()) {
                throw new UsageException("Missing required option: --scenarios (or use --stdin)", true);
            }
            if (stdin && !scenarioValues.isEmpty()) {
                throw new UsageException("Cannot combine --stdin with --scenarios", true);
            }

            List<Path> normalizedScenarios = stdin
                    ? List.of()
                    : scenarioValues.stream().map(Path::of).toList();
            return new CliOptions(
                    normalizedScenarios,
                    fragments,
                    level,
                    format,
                    failOnWarning,
                    stdin,
                    source);
        }

        private static ValidationLevel parseLevel(String value) {
            return switch (value.toLowerCase(Locale.ROOT)) {
                case "document" -> ValidationLevel.DOCUMENT;
                case "set" -> ValidationLevel.SET;
                case "bindings" -> throw new UsageException(
                        "--level bindings is not available yet (binding checks arrive in a later release).",
                        true);
                default -> throw new UsageException("Invalid --level: " + value, true);
            };
        }

        private static OutputFormat parseFormat(String value) {
            return switch (value.toLowerCase(Locale.ROOT)) {
                case "json" -> OutputFormat.JSON;
                case "text" -> OutputFormat.TEXT;
                default -> throw new UsageException("Invalid --format: " + value, true);
            };
        }

        private static String requireValue(String[] args, int index, String option) {
            if (index >= args.length) {
                throw new UsageException("Missing value for " + option, true);
            }
            return args[index];
        }
    }

    @SuppressWarnings("serial")
    static final class UsageException extends RuntimeException {
        private final boolean printUsage;

        UsageException(String message, boolean printUsage) {
            super(message);
            this.printUsage = printUsage;
        }

        boolean printUsage() {
            return printUsage;
        }
    }

    private static final String USAGE_TEXT = """
            Usage: loom-validate --scenarios PATH [--scenarios PATH ...]
                                [--fragments PATH]
                                [--level document|set]
                                [--format json|text]
                                [--fail-on-warning]
                                [--stdin]
                                [--source LABEL]

            L0–L2 validation via ScenarioDocuments. Options --bindings and --dry-run are reserved
            for later releases.
            """;
}