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

import online.digitilius.loom.engine.annotation.ScenarioLoad;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioLoadIndexBuilderTest {

    @Test
    void registersAnnotatedLoaderMethods() {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestLoaders.class)) {
            ScenarioLoadIndexBuilder.build(registry, context);
        }

        assertTrue(registry.contains("items"));
        assertTrue(registry.contains("extras"));
    }

    @Test
    void ignoresBeansWithoutScenarioLoad() {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(PlainBean.class)) {
            ScenarioLoadIndexBuilder.build(registry, context);
        }

        assertFalse(registry.contains("items"));
    }

    @Test
    void rejectsBlankLoaderName() {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(BlankNameConfig.class)) {
            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> ScenarioLoadIndexBuilder.build(registry, context));
            assertTrue(ex.getMessage().contains("@ScenarioLoad value must not be blank"), ex.getMessage());
        }
    }

    @Test
    void rejectsDuplicateLoaderNames() {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(DuplicateConfig.class)) {
            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> ScenarioLoadIndexBuilder.build(registry, context));
            assertTrue(ex.getMessage().contains("Duplicate @ScenarioLoad name: shared"), ex.getMessage());
        }
    }

    @Test
    void rejectsLoaderWithoutLoaderContextParameter() {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(BadParameterConfig.class)) {
            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> ScenarioLoadIndexBuilder.build(registry, context));
            assertTrue(ex.getMessage().contains("must accept LoaderContext"), ex.getMessage());
        }
    }

    @Test
    void rejectsLoaderThatDoesNotReturnMap() {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(BadReturnConfig.class)) {
            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> ScenarioLoadIndexBuilder.build(registry, context));
            assertTrue(ex.getMessage().contains("must return Map"), ex.getMessage());
        }
    }

    @Configuration
    static class TestLoaders {
        @Bean
        ItemsLoader itemsLoader() {
            return new ItemsLoader();
        }

        @Bean
        ExtrasLoader extrasLoader() {
            return new ExtrasLoader();
        }
    }

    @Component
    static class PlainBean {
        public String hello() {
            return "hi";
        }
    }

    static class ItemsLoader {
        @ScenarioLoad("items")
        public Map<String, Object> load(LoaderContext context) {
            return Map.of("items", List.of("one"));
        }
    }

    static class ExtrasLoader {
        @ScenarioLoad("extras")
        public Map<String, Object> load(LoaderContext context) {
            return Map.of();
        }
    }

    @Configuration
    static class BlankNameConfig {
        @Bean
        BlankNameLoader loader() {
            return new BlankNameLoader();
        }
    }

    static class BlankNameLoader {
        @ScenarioLoad("   ")
        public Map<String, Object> load(LoaderContext context) {
            return Map.of();
        }
    }

    @Configuration
    static class DuplicateConfig {
        @Bean
        DuplicateLoader loader() {
            return new DuplicateLoader();
        }
    }

    static class DuplicateLoader {
        @ScenarioLoad("shared")
        public Map<String, Object> first(LoaderContext context) {
            return Map.of();
        }

        @ScenarioLoad("shared")
        public Map<String, Object> second(LoaderContext context) {
            return Map.of();
        }
    }

    @Configuration
    static class BadParameterConfig {
        @Bean
        BadParameterLoader loader() {
            return new BadParameterLoader();
        }
    }

    static class BadParameterLoader {
        @ScenarioLoad("bad-param")
        public Map<String, Object> load(String ignored) {
            return Map.of();
        }
    }

    @Configuration
    static class BadReturnConfig {
        @Bean
        BadReturnLoader loader() {
            return new BadReturnLoader();
        }
    }

    static class BadReturnLoader {
        @ScenarioLoad("bad-return")
        public List<String> load(LoaderContext context) {
            return List.of();
        }
    }
}