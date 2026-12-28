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


import org.springframework.stereotype.Component;

import java.lang.annotation.*;

/**
 * Indicates that the annotated class is a scenario controller.
 *
 * <p>The annotation is a Spring stereotype, so a scanned class carrying it becomes a bean, and
 * bootstrap binds that bean to the scenario named by {@link #id()}:</p>
 *
 * <pre class="code">
 * &#64;ScenarioController(id = "home")
 * &#64;ScenarioDescriptor("classpath:/scenarios/scenario-home.yaml")
 * public class HomeScenarioController {
 * }
 * </pre>
 *
 * <p>The scenario id and the bean name are unrelated: the bean name is the one Spring derives
 * from the class name, {@code homeScenarioController} above. Naming the bean after the scenario
 * would mean declaring a {@code value} attribute here and letting Spring pick it up as a
 * convention-based {@code @Component} name, which Spring Framework 6.2 deprecates and 7.0 stops
 * honouring. A host that needs a particular bean name gives the controller an explicit
 * {@code @Component("...")} of its own.</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Inherited
@Component
public @interface ScenarioController {

    /**
     * Identifier of the scenario this controller serves. Must be the {@code id} of the YAML
     * document that {@link ScenarioDescriptor} points at, and must not be blank unless
     * {@link #generic()} is true.
     */
    String id() default "";

    /**
     * When true, this controller handles every scenario that has no dedicated controller.
     * YAML is supplied at runtime (database artifacts, generators). {@link ScenarioDescriptor}
     * is not required.
     */
    boolean generic() default false;

    /**
     * Keys that {@link online.digitilius.loom.engine.controller.ControllerResult#complete}
     * may return from this scenario. An empty array means any keys are allowed. Ignored when
     * {@link #generic()} is true.
     */
    String[] returns() default {};
}
