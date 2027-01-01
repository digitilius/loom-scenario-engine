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

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DryRunTest {

    private static final Path CAFE_SCENARIOS = Path.of(
            "..",
            "examples",
            "cafe",
            "src",
            "main",
            "resources",
            "scenarios");

    @Test
    void cafeSetDocumentsHandlerOnlyCheckoutSteps() throws IOException {
        assumePathExists(CAFE_SCENARIOS);
        DryRunReport report = DryRun.run(loadDirectory(CAFE_SCENARIOS), null, DryRun.DEFAULT_DEPTH);

        assertThat(report.reachable()).contains(
                "home.welcome",
                "catalog.pick-category",
                "items.list",
                "item.qty",
                "item.add",
                "cart.review");
        // checkout is entered only by cart invoke go-checkout; done is entered only by place-order.
        assertThat(report.unreachable()).containsExactly(
                "checkout.confirm",
                "checkout.done",
                "checkout.note");
        assertThat(report.truncated()).isFalse();
        assertThat(report.handlerEdges())
                .extracting(DryRunReport.HandlerEdge::name)
                .contains("refresh", "add-line", "go-checkout", "place-order");
    }

    @Test
    void unreachableStepIsReported(@TempDir Path dir) throws IOException {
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
                  orphan:
                    body: []
                """);

        DryRunReport report = DryRun.run(List.of(load(file)), null, DryRun.DEFAULT_DEPTH);

        assertThat(report.reachable()).containsExactly("home.live", "home.main");
        assertThat(report.unreachable()).containsExactly("home.orphan");
        assertThat(report.truncated()).isFalse();
    }

    @Test
    void depthLimitTruncatesWalk(@TempDir Path dir) throws IOException {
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
                    actions:
                      - row:
                          - button:
                              text: Next
                              action:
                                type: goto
                                step: s3
                  s3:
                    body: []
                """);

        DryRunReport report = DryRun.run(List.of(load(file)), null, 1);

        assertThat(report.reachable()).containsExactly("home.s0", "home.s1");
        assertThat(report.unreachable()).containsExactly("home.s2", "home.s3");
        assertThat(report.truncated()).isTrue();
    }

    @Test
    void fromStepStartsAtNamedStep(@TempDir Path dir) throws IOException {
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
                  orphan:
                    body: []
                """);

        DryRunReport report = DryRun.run(List.of(load(file)), "live", DryRun.DEFAULT_DEPTH);

        assertThat(report.reachable()).containsExactly("home.live");
        assertThat(report.unreachable()).containsExactly("home.main", "home.orphan");
    }

    @Test
    void nextAfterInputAndDetailsAreGraphEdges(@TempDir Path dir) throws IOException {
        Path parent = dir.resolve("scenario-home.yaml");
        Path child = dir.resolve("scenario-child.yaml");
        Files.writeString(parent, """
                id: home
                start: ask
                steps:
                  ask:
                    body: []
                    input:
                      type: choice
                      target: picked
                      source: items
                      details:
                        scenario: child
                    actions:
                      - row:
                          - button:
                              text: Done
                              action:
                                type: goto
                                step: done
                  done:
                    body: []
                """);
        Files.writeString(child, """
                id: child
                start: view
                steps:
                  view:
                    body: []
                """);

        DryRunReport report = DryRun.run(List.of(load(parent), load(child)), "home.ask", DryRun.DEFAULT_DEPTH);

        assertThat(report.reachable()).contains("home.ask", "home.done", "child.view");
        assertThat(report.unreachable()).isEmpty();
    }

    @Test
    void commitIsAHandlerEdge(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-home.yaml");
        Files.writeString(file, """
                id: home
                start: ask
                steps:
                  ask:
                    next: done
                    body: []
                    input:
                      type: text
                      target: name
                      commit: save
                  done:
                    body: []
                """);

        DryRunReport report = DryRun.run(List.of(load(file)), null, DryRun.DEFAULT_DEPTH);

        assertThat(report.reachable()).contains("home.ask", "home.done");
        assertThat(report.handlerEdges()).contains(new DryRunReport.HandlerEdge("home.ask", "commit", "save"));
    }

    @Test
    void unknownFromStepIsUsageError(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("scenario-home.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);

        assertThatThrownBy(() -> DryRun.run(List.of(load(file)), "missing", DryRun.DEFAULT_DEPTH))
                .isInstanceOf(ValidateCli.UsageException.class)
                .hasMessageContaining("Unknown --dry-run-from step");
    }

    @Test
    void slashFormAndAmbiguousFromStep(@TempDir Path dir) throws IOException {
        Path home = dir.resolve("scenario-home.yaml");
        Path other = dir.resolve("scenario-other.yaml");
        Files.writeString(home, """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(other, """
                id: other
                start: main
                steps:
                  main:
                    body: []
                """);
        List<ScenarioDefinition> definitions = List.of(load(home), load(other));

        DryRunReport fromSlash = DryRun.run(definitions, "other/main", DryRun.DEFAULT_DEPTH);
        assertThat(fromSlash.reachable()).containsExactly("other.main");

        assertThatThrownBy(() -> DryRun.run(definitions, "main", DryRun.DEFAULT_DEPTH))
                .isInstanceOf(ValidateCli.UsageException.class)
                .hasMessageContaining("Ambiguous --dry-run-from step");
    }

    @Test
    void callEdgeReachesChildStart(@TempDir Path dir) throws IOException {
        Path home = dir.resolve("scenario-home.yaml");
        Path child = dir.resolve("scenario-child.yaml");
        Files.writeString(home, """
                id: home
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
                start: view
                steps:
                  view:
                    body: []
                """);

        DryRunReport report = DryRun.run(List.of(load(home), load(child)), null, DryRun.DEFAULT_DEPTH);

        assertThat(report.reachable()).contains("home.main", "child.view");
        assertThat(report.unreachable()).isEmpty();
    }

    @Test
    void negativeDepthRejected() {
        assertThatThrownBy(() -> DryRun.run(List.of(), null, -1))
                .isInstanceOf(ValidateCli.UsageException.class)
                .hasMessageContaining("--dry-run-depth must be >= 0");
    }

    private static List<ScenarioDefinition> loadDirectory(Path directory) throws IOException {
        List<ScenarioDefinition> definitions = new ArrayList<>();
        try (var stream = Files.list(directory)) {
            for (Path file : stream.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.startsWith("scenario-") && (name.endsWith(".yaml") || name.endsWith(".yml"))) {
                    definitions.add(load(file));
                }
            }
        }
        return definitions;
    }

    private static ScenarioDefinition load(Path file) throws IOException {
        String yaml = Files.readString(file);
        return new ScenarioYamlLoader().load(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)),
                file.toString());
    }

    private static void assumePathExists(Path path) {
        if (!Files.exists(path)) {
            throw new org.opentest4j.TestAbortedException("Missing path: " + path.toAbsolutePath());
        }
    }
}
