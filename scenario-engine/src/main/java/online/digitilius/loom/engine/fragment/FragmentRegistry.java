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

package online.digitilius.loom.engine.fragment;

import online.digitilius.loom.engine.model.fragment.ScenarioFragment;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class FragmentRegistry {

    private final Map<String, ScenarioFragment> fragments = new ConcurrentHashMap<>();
    private volatile boolean frozen;

    public void register(ScenarioFragment fragment) {
        if (frozen) {
            throw new ScenarioParseException("FragmentRegistry is frozen; registration is only allowed during bootstrap");
        }
        if (fragments.containsKey(fragment.name())) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, "", "Duplicate fragment name: " + fragment.name());
        }
        fragments.put(fragment.name(), fragment);
    }

    public Optional<ScenarioFragment> find(String name) {
        return Optional.ofNullable(fragments.get(name));
    }

    public ScenarioFragment require(String name) {
        ScenarioFragment fragment = fragments.get(name);
        if (fragment == null) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, "", "Unknown fragment: " + name);
        }
        return fragment;
    }

    public void freeze() {
        frozen = true;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public boolean isEmpty() {
        return fragments.isEmpty();
    }
}
