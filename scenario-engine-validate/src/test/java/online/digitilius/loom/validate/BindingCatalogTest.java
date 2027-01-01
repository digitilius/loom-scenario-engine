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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BindingCatalogTest {

    @Test
    void loadsPlanShape(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("bindings.yaml");
        Files.writeString(file, """
                scenarios:
                  home:
                    controller: true
                    actions: [refresh]
                    commit: []
                    loads: [cartButton]
                    sources: [menu-categories]
                    enums: []
                """);

        BindingCatalog catalog = BindingCatalog.load(file);

        assertThat(catalog.scenario("home")).isPresent();
        ScenarioBindings home = catalog.scenario("home").orElseThrow();
        assertThat(home.controller()).isTrue();
        assertThat(home.actions()).containsExactly("refresh");
        assertThat(home.loads()).containsExactly("cartButton");
        assertThat(home.sources()).containsExactly("menu-categories");
        assertThat(home.stepHandlers()).isNull();
        assertThat(home.contextKeys()).isNull();
        assertThat(catalog.scenario("missing")).isEmpty();
    }

    @Test
    void omittedControllerDefaultsToTrue(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("bindings.yaml");
        Files.writeString(file, """
                scenarios:
                  home: {}
                """);

        ScenarioBindings home = BindingCatalog.load(file).scenario("home").orElseThrow();

        assertThat(home.controller()).isTrue();
        assertThat(home.actions()).isEmpty();
    }

    @Test
    void rejectsUnknownRootField(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("bindings.yaml");
        Files.writeString(file, """
                scenarios: {}
                extra: true
                """);

        assertThatThrownBy(() -> BindingCatalog.load(file))
                .isInstanceOf(BindingCatalogException.class)
                .hasMessageContaining("Unknown field extra");
    }

    @Test
    void rejectsNonBooleanController(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("bindings.yaml");
        Files.writeString(file, """
                scenarios:
                  home:
                    controller: yesplease
                """);

        assertThatThrownBy(() -> BindingCatalog.load(file))
                .isInstanceOf(BindingCatalogException.class)
                .hasMessageContaining("controller must be a boolean");
    }

    @Test
    void missingFileThrowsIo(@TempDir Path dir) {
        Path missing = dir.resolve("nope.yaml");

        assertThatThrownBy(() -> BindingCatalog.load(missing))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Bindings file not found");
    }
}
