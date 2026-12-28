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
import online.digitilius.loom.engine.model.fragment.ScenarioFragment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FragmentYamlLoaderTest {

    private final FragmentYamlLoader loader = new FragmentYamlLoader();

    @Test
    void loadsMultipleFragmentsFromOneFile() {
        FragmentRegistry registry = new FragmentRegistry();
        loader.loadInto(registry, yaml("""
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                  nav.nextCancel:
                    params:
                      - next
                    actions:
                      - row:
                          - button:
                              textKey: nav.next
                              action:
                                type: goto
                                step: ${next}
                """), "test");

        assertEquals(Set.of(), registry.require("nav.cancel").declaredParams());
        assertEquals(Set.of("next"), registry.require("nav.nextCancel").declaredParams());
        assertEquals(1, registry.require("nav.cancel").actionsRowsRaw().size());
        assertEquals(1, registry.require("nav.nextCancel").actionsRowsRaw().size());
    }

    @Test
    void rejectsDeclaredUnusedParam() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          bad:
                            params:
                              - unused
                            actions:
                              - row:
                                  - button:
                                      textKey: nav.cancel
                                      action:
                                        type: cancel
                        """), "test"));
        assertTrue(ex.getMessage().contains("params mismatch"));
    }

    @Test
    void rejectsUsedUndeclaredParam() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          bad:
                            actions:
                              - row:
                                  - button:
                                      textKey: nav.next
                                      action:
                                        type: goto
                                        step: ${next}
                        """), "test"));
        assertTrue(ex.getMessage().contains("params mismatch"));
    }

    @Test
    void rejectsNestedFragmentReference() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          bad:
                            actions:
                              - fragment:
                                  name: other
                        """), "test"));
        assertTrue(ex.getMessage().contains("exactly one key: row")
                || ex.getMessage().contains("Nested fragment"));
    }

    @Test
    void rejectsNestedFragmentInsideRow() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          bad:
                            body:
                              - row:
                                  - fragment:
                                      name: other
                        """), "test"));
        assertTrue(ex.getMessage().contains("Nested fragment"));
    }

    @Test
    void rejectsEmptyFragment() {
        FragmentRegistry registry = new FragmentRegistry();
        assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          bad: {}
                        """), "test"));
    }

    @Test
    void rejectsEmptyFile() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("# only a comment\n"), "empty.yaml"));
        assertTrue(ex.getMessage().contains("is empty in empty.yaml"));
    }

    @Test
    void rejectsUnknownRootField() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        version: 1
                        fragments:
                          nav.cancel:
                            actions:
                              - row:
                                  - button:
                                      textKey: nav.cancel
                                      action:
                                        type: cancel
                        """), "test"));
        assertTrue(ex.getMessage().contains("unknown field in test: version"));
    }

    @Test
    void rejectsMalformedYamlAndNamesTheSource() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          bad:
                            actions: [
                        """), "broken.yaml"));
        assertTrue(ex.getMessage().contains("broken.yaml"));
        assertTrue(ex.getMessage().contains("not valid YAML"));
    }

    @Test
    void rejectsDuplicateFragmentNameInOneFile() {
        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loader.loadInto(registry, yaml("""
                        fragments:
                          shared:
                            actions:
                              - row:
                                  - button:
                                      textKey: nav.cancel
                                      action:
                                        type: cancel
                          shared:
                            actions:
                              - row:
                                  - button:
                                      textKey: nav.back
                                      action:
                                        type: cancel
                        """), "test"));
        assertTrue(ex.getMessage().contains("duplicate key"));
    }

    @Test
    void rejectsDuplicateFragmentNamesAcrossFiles(@TempDir Path tempDir) throws IOException {
        Path dir = tempDir.resolve("fragments");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("a.yaml"), """
                fragments:
                  shared:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);
        Files.writeString(dir.resolve("b.yaml"), """
                fragments:
                  shared:
                    actions:
                      - row:
                          - button:
                              textKey: nav.back
                              action:
                                type: cancel
                """);

        FragmentRegistry registry = new FragmentRegistry();
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                new FragmentDirectoryLoader().loadInto(registry, dir));
        assertTrue(ex.getMessage().contains("Duplicate fragment name"));
    }

    @Test
    void infersPlaceholdersFromAllScalars() {
        FragmentRegistry registry = new FragmentRegistry();
        loader.loadInto(registry, yaml("""
                fragments:
                  header:
                    params:
                      - titleKey
                      - next
                    body:
                      - row:
                          - message: ${titleKey}
                    actions:
                      - row:
                          - button:
                              textKey: nav.next
                              action:
                                type: goto
                                step: ${next}
                """), "test");

        ScenarioFragment fragment = registry.require("header");
        assertEquals(Set.of("titleKey", "next"), fragment.declaredParams());
    }

    private static ByteArrayInputStream yaml(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
