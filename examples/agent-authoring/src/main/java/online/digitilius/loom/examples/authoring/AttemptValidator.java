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

package online.digitilius.loom.examples.authoring;

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.parse.FragmentLoadResult;
import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.engine.parse.ValidationIssue;
import online.digitilius.loom.engine.parse.ValidationReport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs one recorded attempt through {@link ScenarioDocuments} and {@link ValidateCli}.
 */
public final class AttemptValidator {

    private AttemptValidator() {
    }

    public static ValidationReport validateFacade(Path taskDir, TaskManifest manifest, AttemptExpectation attempt)
            throws IOException {
        Path fragmentsPath = resolveFragments(taskDir, manifest, attempt);
        if (manifest.setLevel()) {
            Path scenariosDir = taskDir.resolve(attempt.scenariosDir());
            if (fragmentsPath == null) {
                return ScenarioDocuments.validate(scenariosDir, null);
            }
            return ScenarioDocuments.validate(scenariosDir, fragmentsPath);
        }
        Path scenarioFile = taskDir.resolve(attempt.scenario());
        String source = scenarioFile.getFileName().toString();
        String yaml = Files.readString(scenarioFile);
        if (fragmentsPath == null) {
            return ScenarioDocuments.validateYaml(source, yaml);
        }
        FragmentLoadResult loaded = ScenarioDocuments.loadFragments(fragmentsPath);
        List<ValidationIssue> merged = new ArrayList<>(loaded.report().issues());
        merged.addAll(ScenarioDocuments.validateYaml(source, yaml, loaded.registry()).issues());
        return ValidationReport.of(merged);
    }

    public static CliRun validateCli(Path taskDir, TaskManifest manifest, AttemptExpectation attempt)
            throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(resolveLoomValidateBinary(taskDir).toString());
        if (manifest.setLevel()) {
            command.add("--level");
            command.add("set");
            command.add("--scenarios");
            command.add(taskDir.resolve(attempt.scenariosDir()).toString());
        } else {
            command.add("--scenarios");
            command.add(taskDir.resolve(attempt.scenario()).toString());
        }
        Path fragmentsPath = resolveFragments(taskDir, manifest, attempt);
        if (fragmentsPath != null) {
            command.add("--fragments");
            command.add(fragmentsPath.toString());
        }
        command.add("--format");
        command.add("json");

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(false);
        Process process = builder.start();
        String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException("loom-validate timed out for " + attempt.label());
        }
        return new CliRun(process.exitValue(), stdout, stderr);
    }

    private static Path resolveLoomValidateBinary(Path taskDir) throws IOException {
        String override = System.getProperty("loom.validate.bin");
        if (override != null && !override.isBlank()) {
            Path path = Path.of(override);
            if (!Files.isExecutable(path)) {
                throw new IOException("loom.validate.bin is not executable: " + path);
            }
            return path.toAbsolutePath().normalize();
        }
        Path repoRoot = taskDir.resolve("../../../..").normalize();
        Path installed = repoRoot.resolve(
                "scenario-engine-validate/build/install/loom-validate/bin/loom-validate");
        if (Files.isExecutable(installed)) {
            return installed.toAbsolutePath().normalize();
        }
        throw new IOException(
                "loom-validate not found at " + installed + "; run :scenario-engine-validate:installDist");
    }

    public static String checkExpectations(ValidationReport report, AttemptExpectation attempt) {
        if (report.ok() != attempt.expectOk()) {
            return "expected ok=" + attempt.expectOk() + " but got ok=" + report.ok()
                    + " issues=" + summarizeIssues(report);
        }
        Set<String> actualCodes = report.issues().stream()
                .map(issue -> issue.code().name())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        for (String expected : attempt.codes()) {
            if (!actualCodes.contains(expected)) {
                return "missing diagnostic code " + expected + "; actual=" + actualCodes;
            }
        }
        return null;
    }

    public static String summarizeIssues(ValidationReport report) {
        return report.issues().stream()
                .map(issue -> issue.code().name() + "@" + issue.pointer())
                .collect(Collectors.joining(", "));
    }

    private static Path resolveFragments(Path taskDir, TaskManifest manifest, AttemptExpectation attempt) {
        String path = attempt.fragmentsExplicit() ? attempt.fragments() : manifest.fragments();
        if (path == null) {
            return null;
        }
        return taskDir.resolve(path);
    }

    public record CliRun(int exitCode, String stdout, String stderr) {
    }
}