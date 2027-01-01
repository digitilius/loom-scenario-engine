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

import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.engine.parse.ValidationReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Offline runner for the agent-authoring benchmark (no network, no LLM).
 */
public final class AgentAuthoringHarnessMain {

    public static void main(String[] args) throws IOException {
        Path root = args.length > 0 ? Path.of(args[0]) : Path.of(".");
        Path recorded = root.resolve("recorded");
        Path golden = root.resolve("golden");

        List<String> failures = new ArrayList<>();
        failures.addAll(runGolden(golden));
        failures.addAll(runRecorded(recorded));

        if (failures.isEmpty()) {
            System.out.println("agent-authoring benchmark: OK");
            return;
        }
        System.err.println("agent-authoring benchmark: FAILED");
        for (String failure : failures) {
            System.err.println("  - " + failure);
        }
        System.exit(1);
    }

    static List<String> runGolden(Path goldenRoot) throws IOException {
        List<String> failures = new ArrayList<>();
        if (!Files.isDirectory(goldenRoot)) {
            return failures;
        }
        try (Stream<Path> files = Files.walk(goldenRoot)) {
            List<Path> yamlFiles = files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yaml")
                            || path.getFileName().toString().endsWith(".yml"))
                    .sorted()
                    .toList();
            for (Path file : yamlFiles) {
                String source = goldenRoot.relativize(file).toString();
                String yaml = Files.readString(file);
                ValidationReport report = ScenarioDocuments.validateYaml(source, yaml);
                if (!report.ok()) {
                    failures.add("golden " + source + ": " + AttemptValidator.summarizeIssues(report));
                }
            }
        }
        return failures;
    }

    static List<String> runRecorded(Path recordedRoot) throws IOException {
        List<String> failures = new ArrayList<>();
        for (TaskManifest manifest : TaskManifestLoader.loadAll(recordedRoot)) {
            Path taskDir = recordedRoot.resolve(manifest.taskId());
            for (AttemptExpectation attempt : manifest.attempts()) {
                String label = manifest.taskId() + "/" + attempt.label();
                try {
                    ValidationReport report = AttemptValidator.validateFacade(taskDir, manifest, attempt);
                    String mismatch = AttemptValidator.checkExpectations(report, attempt);
                    if (mismatch != null) {
                        failures.add(label + " (facade): " + mismatch);
                        continue;
                    }
                    AttemptValidator.CliRun cli = AttemptValidator.validateCli(taskDir, manifest, attempt);
                    int expectedExit = attempt.expectOk() ? 0 : 1;
                    if (cli.exitCode() != expectedExit) {
                        failures.add(label + " (cli): exit " + cli.exitCode() + " expected " + expectedExit);
                    }
                } catch (IOException | InterruptedException ex) {
                    failures.add(label + ": " + ex.getMessage());
                }
            }
            List<AttemptExpectation> attempts = manifest.attempts();
            if (!attempts.isEmpty() && !attempts.get(attempts.size() - 1).expectOk()) {
                failures.add(manifest.taskId() + ": last attempt is not converged (expectOk=false)");
            }
        }
        return failures;
    }
}