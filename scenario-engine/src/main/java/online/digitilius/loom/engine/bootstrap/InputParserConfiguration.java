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

import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class InputParserConfiguration {

    @Bean
    public Clock scenarioInputClock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    public InputParserRegistry inputParserRegistry(Clock scenarioInputClock) {
        return InputParserRegistry.createDefault(scenarioInputClock);
    }

    @Bean
    public InputValidatorRegistry inputValidatorRegistry(Clock scenarioInputClock) {
        return InputValidatorRegistry.createDefault(scenarioInputClock);
    }
}
