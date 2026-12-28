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

package online.digitilius.loom.engine.choice;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ChoiceProviderRegistry {

    private final Map<String, ChoiceProvider> providers = new ConcurrentHashMap<>();
    private volatile boolean frozen;

    public void register(String source, ChoiceProvider provider) {
        if (frozen) {
            throw new IllegalStateException("ChoiceProviderRegistry is frozen");
        }
        providers.put(source, provider);
    }

    public ChoiceProvider get(String source) {
        return providers.get(source);
    }

    public boolean contains(String source) {
        return providers.containsKey(source);
    }

    public void freeze() {
        frozen = true;
    }

    Map<String, ChoiceProvider> providersView() {
        return Collections.unmodifiableMap(providers);
    }
}
