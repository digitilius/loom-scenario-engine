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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthoringCoverageTest {

    private static final String VALID = """
            id: demo
            start: main
            steps:
              main:
                body: []
            """;

    private static final String FRAGMENT = """
            fragments:
              nav.cancel:
                actions:
                  - row:
                      - button:
                          textKey: nav.cancel
                          action:
                            type: cancel
            """;

    @TempDir
    Path root;

    @Test
    void validateYamlLoadsInlineFragmentsAndDefaultSource() throws Exception {
        AuthoringValidation validation = validation();
        String scenario = """
                id: demo
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - fragment:
                          name: nav.cancel
                """;

        Map<String, Object> report = validation.validateYaml(scenario, "  ", FRAGMENT);

        assertThat(report.get("ok")).isEqualTo(true);
    }

    @Test
    void validateFilesCoversDocumentSetFragmentsAndLevelErrors() throws Exception {
        Files.writeString(root.resolve("scenario-home.yaml"), VALID);
        Files.writeString(root.resolve("nav.fragment.yaml"), FRAGMENT);
        Path nested = root.resolve("set");
        Files.createDirectories(nested);
        Files.writeString(nested.resolve("scenario-home.yaml"), VALID.replace("id: demo", "id: nested"));
        AuthoringValidation validation = validation();

        Map<String, Object> document = validation.validateFiles(
                List.of("scenario-home.yaml"), "nav.fragment.yaml", "  ", "document");
        assertThat(document.get("ok")).isEqualTo(true);

        Map<String, Object> set = validation.validateFiles(
                List.of("scenario-home.yaml", "set"), null, null, "set");
        assertThat(set.get("ok")).isEqualTo(true);

        Map<String, Object> directoryDocument = validation.validateFiles(
                List.of("set"), null, null, "document");
        assertThat(directoryDocument.get("ok")).isEqualTo(true);

        assertThatThrownBy(() -> validation.validateFiles(List.of(), null, null, null))
                .isInstanceOf(AuthoringException.class);
        assertThatThrownBy(() -> validation.validateFiles(List.of("scenario-home.yaml"), null, null, "nope"))
                .isInstanceOf(AuthoringException.class)
                .hasMessageContaining("Invalid level");
        assertThatThrownBy(() -> validation.validateFiles(List.of("scenario-home.yaml"), null, null, "bindings"))
                .isInstanceOf(AuthoringException.class)
                .hasMessageContaining("requires bindings");
    }

    @Test
    void validateFilesRejectsBrokenBindings() throws Exception {
        Files.writeString(root.resolve("scenario-home.yaml"), VALID);
        Files.writeString(root.resolve("bindings.yaml"), "not-a-catalog: true\n");
        AuthoringValidation validation = validation();

        assertThatThrownBy(() -> validation.validateFiles(
                List.of("scenario-home.yaml"), null, "bindings.yaml", "bindings"))
                .isInstanceOf(AuthoringException.class);
    }

    @Test
    void dryRunCoversFileStartDepthAndInvalidFromStep() throws Exception {
        Files.writeString(root.resolve("scenario-home.yaml"), VALID);
        Files.writeString(root.resolve("broken.yaml"), "id: [\n");
        AuthoringValidation validation = validation();

        Map<String, Object> fileRun = validation.dryRun("scenario-home.yaml", "  ", "main", 8);
        assertThat(fileRun.get("ok")).isEqualTo(true);
        assertThat(fileRun.get("level")).isEqualTo("document");
        assertThat(fileRun.get("dryRun")).isNotNull();

        Map<String, Object> failed = validation.dryRun("broken.yaml", null, null, null);
        assertThat(failed.get("ok")).isEqualTo(false);
        assertThat(failed.get("dryRun")).isNull();

        assertThatThrownBy(() -> validation.dryRun("  ", null, null, null))
                .isInstanceOf(AuthoringException.class);
        assertThatThrownBy(() -> validation.dryRun("scenario-home.yaml", null, "missing", 4))
                .isInstanceOf(AuthoringException.class)
                .hasMessageContaining("Unknown");
    }

    @Test
    void rejectsOversizedYamlAndTooManyFiles() throws Exception {
        AuthoringValidation validation = validation();
        String huge = "x".repeat(AuthoringLimits.MAX_DOCUMENT_BYTES + 1);
        assertThatThrownBy(() -> validation.validateYaml(huge, "big.yaml", null))
                .isInstanceOf(AuthoringException.class)
                .extracting(ex -> ((AuthoringException) ex).code())
                .isEqualTo(AuthoringException.INPUT_LIMIT);

        Path many = root.resolve("many");
        Files.createDirectories(many);
        for (int i = 0; i < AuthoringLimits.MAX_FILES + 1; i++) {
            Files.writeString(many.resolve("scenario-" + i + ".yaml"), VALID);
        }
        assertThatThrownBy(() -> validation.validateFiles(List.of("many"), null, null, null))
                .isInstanceOf(AuthoringException.class)
                .extracting(ex -> ((AuthoringException) ex).code())
                .isEqualTo(AuthoringException.INPUT_LIMIT);
    }

    @Test
    void rootRejectsBlankAbsoluteAndMissingDirectory() throws Exception {
        AuthoringRoot sandbox = new AuthoringRoot(root);
        assertThatThrownBy(() -> sandbox.resolve(" "))
                .isInstanceOf(AuthoringException.class);
        assertThatThrownBy(() -> sandbox.resolve(root.getParent().resolve("outside.yaml").toString()))
                .isInstanceOf(AuthoringException.class);
        Path missing = sandbox.resolve("missing.yaml");
        assertThat(missing.getFileName().toString()).isEqualTo("missing.yaml");

        Path file = root.resolve("not-a-dir");
        Files.writeString(file, "x");
        assertThatThrownBy(() -> new AuthoringRoot(file))
                .hasMessageContaining("not a directory");
        assertThat(sandbox.root()).isEqualTo(root.toAbsolutePath().normalize());
    }

    @Test
    void specRejectsUnknownSectionAndBlankSectionReturnsToc() {
        String spec = ClasspathDocs.spec();
        assertThat(DslSpecSections.section(spec, "  ")).contains("Lexical rules");
        assertThatThrownBy(() -> DslSpecSections.section(spec, "no-such-section"))
                .isInstanceOf(AuthoringException.class);
        assertThat(DslSpecSections.section(spec, "Appendix A. Open questions")).contains("Open questions");
    }

    @Test
    void jsonSupportRejectsInvalidJson() {
        assertThatThrownBy(() -> JsonSupport.readMap("{"))
                .isInstanceOf(IllegalStateException.class);
    }

    private AuthoringValidation validation() throws Exception {
        return new AuthoringValidation(new AuthoringRoot(root));
    }
}
