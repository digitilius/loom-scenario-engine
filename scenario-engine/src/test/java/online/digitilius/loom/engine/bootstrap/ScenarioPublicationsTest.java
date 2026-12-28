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

import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioPublicationsTest {

    @Test
    void pinIsClearedAfterTheActionReturnsOrThrowsAndNestedCallsKeepTheOuterWorld() {
        ScenarioPublications publications = wired();
        assertFalse(ScenarioPublications.pinHeld());
        publications.pin(() -> null);
        assertFalse(ScenarioPublications.pinHeld());

        publications.seal();
        publications.pin(() -> {
            assertTrue(ScenarioPublications.pinHeld());
            DeployedWorld outer = publications.current();
            publications.commit(base -> base.withLoaders(Map.of()), null);
            assertThrows(IllegalStateException.class, () -> publications.pin(() -> {
                assertSame(outer, publications.current());
                throw new IllegalStateException("boom");
            }));
            assertTrue(ScenarioPublications.pinHeld());
            assertSame(outer, publications.current());
            return null;
        });
        assertFalse(ScenarioPublications.pinHeld());
    }

    private static ScenarioPublications wired() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        ScenarioControllerRegistry controllers = new ScenarioControllerRegistry();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioPublications publications = new ScenarioPublications();
        publications.bind(scenarios, controllers, handlers, null);
        scenarios.attachDeployedWorld(publications);
        controllers.attachDeployedWorld(publications);
        handlers.attachDeployedWorld(publications);
        return publications;
    }
}
