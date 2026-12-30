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

import online.digitilius.loom.engine.parse.DiagnosticCode;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.io.InputStream;

class ScenarioDescriptorResolver {

    private final ResourceLoader resourceLoader;

    ScenarioDescriptorResolver(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    InputStream openDescriptor(String descriptorPath) throws IOException {
        if (descriptorPath == null || descriptorPath.isBlank()) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_CONTROLLER, "", "@ScenarioDescriptor path must not be blank");
        }
        Resource resource = resourceLoader.getResource(descriptorPath);
        if (!resource.exists()) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_CONTROLLER,
                    descriptorPath,
                    "Scenario descriptor not found: " + descriptorPath);
        }
        return resource.getInputStream();
    }
}
