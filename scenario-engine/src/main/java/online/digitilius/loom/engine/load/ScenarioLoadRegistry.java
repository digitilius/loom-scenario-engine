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

package online.digitilius.loom.engine.load;

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.bootstrap.DeployedWorld;
import online.digitilius.loom.engine.bootstrap.ScenarioPublications;
import org.springframework.stereotype.Component;

import java.lang.reflect.InvocationTargetException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@Component
public class ScenarioLoadRegistry {

    private final Map<String, ScenarioLoadMethod> loaders = new HashMap<>();
    private volatile boolean frozen;
    private ScenarioPublications publications;

    @InternalApi
    public void attachDeployedWorld(ScenarioPublications publications) {
        this.publications = publications;
    }

    /**
     * Loaders stored in this registry's own map. Snapshot capture reads this before the world
     * exists; after publication {@link #contains} and {@link #invoke} read the world.
     */
    @InternalApi
    public Map<String, ScenarioLoadMethod> loaderSnapshot() {
        return Map.copyOf(loaders);
    }

    public void register(String name, ScenarioLoadMethod method) {
        if (frozen) {
            throw new IllegalStateException("ScenarioLoadRegistry is frozen");
        }
        loaders.put(name, method);
    }

    public boolean contains(String name) {
        return visible().containsKey(name);
    }

    public Map<String, Object> invoke(String name, LoaderContext context) {
        ScenarioLoadMethod handler = visible().get(name);
        if (handler == null) {
            throw new IllegalStateException("Unknown load: " + name);
        }
        try {
            Object value = handler.method().invoke(handler.bean(), context);
            return asPatch(value, name);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Loader " + name + " is not accessible", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(
                    cause.getMessage() == null ? "Load failed" : cause.getMessage(),
                    cause);
        }
    }

    public void freeze() {
        frozen = true;
    }

    Map<String, ScenarioLoadMethod> loadersView() {
        return Collections.unmodifiableMap(visible());
    }

    private Map<String, ScenarioLoadMethod> visible() {
        if (publications != null) {
            DeployedWorld world = publications.current();
            if (world != null) {
                return world.loaders();
            }
        }
        return loaders;
    }

    private static Map<String, Object> asPatch(Object value, String name) {
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalStateException("Loader " + name + " must return Map");
        }
        Map<String, Object> patch = new HashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            patch.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return patch;
    }
}
