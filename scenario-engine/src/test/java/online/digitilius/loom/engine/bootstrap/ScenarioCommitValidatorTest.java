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

package online.digitilius.loom.engine.bootstrap;

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioCommitValidatorTest {

    @Test
    void commitOnNoneRejectedAtLoad(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), homeYaml());
        Files.writeString(tempDir.resolve("scenario-s.yaml"), """
                id: s
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: none
                      target: x
                      commit: save
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> load(tempDir));
        assertTrue(ex.getMessage().contains("commit is not supported when type is none"));
    }

    @Test
    void missingValueParameterFailsBootstrap(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadRegistry(tempDir, textCommitYaml("save"));
        ScenarioHandlerRegistry handlers = handlers(
                new ScenarioHandlerMethod(new SaveNoParam(), SaveNoParam.class.getMethod("save")));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCommitValidator.validateRegistered(registry, handlers));

        assertTrue(ex.getMessage().contains("must declare exactly one value parameter"), ex.getMessage());
        assertTrue(ex.getMessage().contains("input type text"));
    }

    @Test
    void wrongValueParameterTypeFailsBootstrap(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadRegistry(tempDir, textCommitYaml("save"));
        ScenarioHandlerRegistry handlers = handlers(
                new ScenarioHandlerMethod(new SaveLong(), SaveLong.class.getMethod("save", Long.class)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCommitValidator.validateRegistered(registry, handlers));

        assertTrue(ex.getMessage().contains("java.lang.String"), ex.getMessage());
    }

    @Test
    void invokeOfValueParameterHandlerFailsBootstrap(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), homeYaml());
        Files.writeString(tempDir.resolve("scenario-s.yaml"), """
                id: s
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      commit: save
                    actions:
                      - row:
                          - button:
                              text: Invoke
                              action:
                                type: invoke
                                name: save
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioHandlerRegistry handlers = handlers(
                new ScenarioHandlerMethod(new SaveString(), SaveString.class.getMethod("save", String.class)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCommitValidator.validateRegistered(registry, handlers));

        assertTrue(ex.getMessage().contains("Invoke action save references value-parameter handler"));
    }

    @Test
    void genericControllerCommitSignatureChecked(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadRegistry(tempDir, textCommitYaml("answer"));
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerAction(
                ScenarioHandlerRegistry.GENERIC_SCENARIO_ID,
                "answer",
                new ScenarioHandlerMethod(new AnswerNoParam(), AnswerNoParam.class.getMethod("answer")));
        handlers.freeze();

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCommitValidator.validateRegistered(registry, handlers));
        assertTrue(ex.getMessage().contains("Commit handler"), ex.getMessage());
    }

    private static String textCommitYaml(String action) {
        return """
                id: s
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      commit: %s
                """.formatted(action);
    }

    private static String homeYaml() {
        return """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """;
    }

    private static ScenarioRegistry loadRegistry(Path tempDir, String yaml) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), homeYaml());
        Files.writeString(tempDir.resolve("scenario-s.yaml"), yaml);
        return load(tempDir);
    }

    private static ScenarioRegistry load(Path tempDir) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioHandlerRegistry handlers(ScenarioHandlerMethod action) {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerAction("s", "save", action);
        handlers.registerAction("s", "answer", action);
        handlers.freeze();
        return handlers;
    }

    static final class SaveNoParam {
        @Action("save")
        public ControllerResult save() {
            return ControllerResult.stay();
        }
    }

    static final class SaveLong {
        @Action("save")
        public ControllerResult save(Long value) {
            return ControllerResult.stay();
        }
    }

    static final class SaveString {
        @Action("save")
        public ControllerResult save(String value) {
            return ControllerResult.stay();
        }
    }

    static final class AnswerNoParam {
        @Action("answer")
        public ControllerResult answer() {
            return ControllerResult.stay();
        }
    }
}