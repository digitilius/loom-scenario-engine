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

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.parse.FragmentYamlLoader;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;

/**
 * Loads fragment YAML from the classpath into {@link FragmentRegistry}.
 */
final class ClasspathFragmentLoader {

    static final String DEFAULT_LOCATION_PATTERN = "classpath*:/fragments/**/*.yaml";

    private final FragmentYamlLoader yamlLoader = new FragmentYamlLoader();
    private final ResourcePatternResolver resolver;

    ClasspathFragmentLoader() {
        this(new PathMatchingResourcePatternResolver());
    }

    ClasspathFragmentLoader(ResourcePatternResolver resolver) {
        this.resolver = resolver;
    }

    void loadInto(FragmentRegistry registry) {
        loadInto(registry, DEFAULT_LOCATION_PATTERN);
    }

    void loadInto(FragmentRegistry registry, String locationPattern) {
        loadResources(registry, locationPattern);
        if (DEFAULT_LOCATION_PATTERN.equals(locationPattern)) {
            loadResources(registry, "classpath*:/fragments/**/*.yml");
        }
    }

    private void loadResources(FragmentRegistry registry, String locationPattern) {
        Resource[] resources;
        try {
            resources = resolver.getResources(locationPattern);
        } catch (IOException ex) {
            throw new ScenarioParseException("Failed to scan fragments at " + locationPattern + ": " + ex.getMessage());
        }
        for (Resource resource : resources) {
            if (!resource.exists() || !resource.isReadable()) {
                continue;
            }
            String filename = resource.getFilename();
            if (filename == null || !(filename.endsWith(".yaml") || filename.endsWith(".yml"))) {
                continue;
            }
            String source = describe(resource);
            try (InputStream in = resource.getInputStream()) {
                yamlLoader.loadInto(registry, in, source);
            } catch (IOException ex) {
                throw new ScenarioParseException("Failed to load fragment resource " + source + ": " + ex.getMessage());
            }
        }
    }

    private static String describe(Resource resource) {
        try {
            return resource.getURI().toString();
        } catch (IOException ex) {
            String filename = resource.getFilename();
            return filename != null ? filename : resource.toString();
        }
    }
}
