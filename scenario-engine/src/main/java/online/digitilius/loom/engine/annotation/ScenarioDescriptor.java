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

package online.digitilius.loom.engine.annotation;

import org.springframework.core.annotation.AliasFor;

import java.lang.annotation.*;

/**
 * Indicates that the annotated {@link ScenarioController} is linked to a YAML scenario descriptor.
 * This annotation defines the source of the scenario definition that will be executed by the engine.
 *
 * The descriptor can be located in classpath, filesystem or external storage depending on engine configuration.
 *
 * @see ScenarioController
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Inherited
public @interface ScenarioDescriptor {

    String VALUE_ATTRIBUTE = "value";
    String PATH_ATTRIBUTE = "path";

    /**
     * Path or identifier of the scenario descriptor.
     * If only a file name is provided, it is resolved relative to the controller package or default scenario location.
     */
    @AliasFor(PATH_ATTRIBUTE)
    String value() default "";

    /**
     * Path or identifier of the scenario descriptor.
     * If only a file name is provided, it is resolved relative to the controller package or default scenario location.
     */
    @AliasFor(VALUE_ATTRIBUTE)
    String path() default "";
}