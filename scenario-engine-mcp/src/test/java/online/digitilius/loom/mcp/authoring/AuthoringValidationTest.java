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

import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.validate.ValidationJsonFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthoringValidationTest {

    private static final String VALID = """
            id: demo
            start: main
            steps:
              main:
                body: []
            """;

    @TempDir
    Path root;

    @Test
    void validateYamlMatchesFacadeJson() throws Exception {
        AuthoringValidation validation = new AuthoringValidation(new AuthoringRoot(root));

        Map<String, Object> actual = validation.validateYaml(VALID, "paste.yaml", null);
        Map<String, Object> expected = ValidationJsonFormat.reportMap(
                ScenarioDocuments.validateYaml("paste.yaml", VALID));

        assertThat(actual).isEqualTo(expected);
        assertThat(actual.get("ok")).isEqualTo(true);
    }

    @Test
    void validateFilesWithBindingsReturnsL3Envelope() throws Exception {
        Path scenarios = root.resolve("scenarios");
        Files.createDirectories(scenarios);
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: welcome
                steps:
                  welcome:
                    load: cartButton
                    body: []
                """);
        Path bindings = root.resolve("bindings.yaml");
        Files.writeString(bindings, """
                scenarios:
                  home:
                    controller: true
                    actions: []
                    commit: []
                    loads: []
                    sources: []
                """);
        AuthoringValidation validation = new AuthoringValidation(new AuthoringRoot(root));

        Map<String, Object> envelope = validation.validateFiles(
                List.of("scenarios"), null, "bindings.yaml", null);

        assertThat(envelope.get("bindings")).isEqualTo("checked");
        assertThat(envelope.get("ok")).isEqualTo(false);
        assertThat(envelope.get("issues").toString()).contains("BIND_LOAD");
    }

    @Test
    void dryRunReportsUnreachableStep() throws Exception {
        Files.writeString(root.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                  orphan:
                    body: []
                """);
        AuthoringValidation validation = new AuthoringValidation(new AuthoringRoot(root));

        Map<String, Object> envelope = validation.dryRun(".", null, null, null);

        assertThat(envelope.get("ok")).isEqualTo(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> dryRun = (Map<String, Object>) envelope.get("dryRun");
        assertThat(dryRun.get("unreachable").toString()).contains("home.orphan");
    }

    @Test
    void rejectsPathOutsideRoot() throws Exception {
        AuthoringValidation validation = new AuthoringValidation(new AuthoringRoot(root));

        assertThatThrownBy(() -> validation.validateFiles(List.of("../secret.yaml"), null, null, null))
                .isInstanceOf(AuthoringException.class)
                .extracting(ex -> ((AuthoringException) ex).code())
                .isEqualTo(AuthoringException.PATH_DENIED);
    }
}
