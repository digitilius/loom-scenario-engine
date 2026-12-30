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

package online.digitilius.loom.autoconfigure.engine;

import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;
import online.digitilius.loom.engine.bootstrap.ScenarioHotDeployer;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HotDeployDiagnosticsTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EngineAutoConfiguration.class))
            .withBean(HomeController.class);

    @Test
    void hotDeployUnknownLoadReportsBindLoadAndPointer() {
        contextRunner.run(context -> {
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);

            assertThatThrownBy(() -> deployer.deployYaml("""
                    id: home
                    start: main
                    steps:
                      main:
                        load: missing
                        body:
                          - row:
                              - text: "Home"
                    """))
                    .isInstanceOf(ScenarioParseException.class)
                    .satisfies(thrown -> {
                        ScenarioParseException ex = (ScenarioParseException) thrown;
                        assertThat(ex.getMessage()).contains("Load not found: name=missing");
                        assertThat(ex.getCode()).isEqualTo(DiagnosticCode.BIND_LOAD);
                        assertThat(ex.getPointer()).isEqualTo("/steps/main/load");
                    });
            assertThat(registry.require("home").steps().get("main").load()).isNull();
        });
    }

    @Test
    void hotDeployUnknownScenarioActionReportsRefScenario() {
        contextRunner.run(context -> {
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            assertThatThrownBy(() -> deployer.deployYaml("""
                    id: home
                    start: main
                    steps:
                      main:
                        body:
                          - row:
                              - text: "Home"
                        actions:
                          - row:
                              - button:
                                  text: "Open"
                                  action:
                                    type: scenario
                                    id: missing-target
                    """))
                    .isInstanceOf(ScenarioParseException.class)
                    .satisfies(thrown -> {
                        ScenarioParseException ex = (ScenarioParseException) thrown;
                        assertThat(ex.getCode()).isEqualTo(DiagnosticCode.REF_SCENARIO);
                        assertThat(ex.getPointer()).isEqualTo("/steps/main/actions/0/row/0/button/action/id");
                        assertThat(ex.getMessage()).contains("missing-target");
                    });
        });
    }

    @ScenarioController(id = "home")
    @ScenarioDescriptor("classpath:/scenarios/scenario-home.yaml")
    static class HomeController {
    }
}
