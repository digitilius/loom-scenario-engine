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

package online.digitilius.loom.cafe;

import online.digitilius.loom.cafe.cli.CliScenarioRunner;
import online.digitilius.loom.cafe.max.CafeMaxApiStub;
import online.digitilius.loom.cafe.telegram.TelegramScenarioRunner;
import online.digitilius.loom.max.MaxAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class CafeProfileContextTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CafeApplication.class)
            .withPropertyValues("scenario.engine.root=home");

    @Test
    void cliProfileDoesNotLoadMaxAdapter() {
        runner.withPropertyValues("spring.profiles.active=cli")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(MaxAdapter.class);
                    assertThat(context).hasSingleBean(CliScenarioRunner.class);
                    assertThat(context).doesNotHaveBean(TelegramScenarioRunner.class);
                });
    }

    @Test
    void telegramProfileDoesNotLoadMaxAdapter() {
        runner.withPropertyValues(
                        "spring.profiles.active=telegram",
                        "cafe.telegram.token=test-token")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(MaxAdapter.class);
                    assertThat(context).hasSingleBean(TelegramScenarioRunner.class);
                    assertThat(context).doesNotHaveBean(CliScenarioRunner.class);
                });
    }

    @Test
    void maxProfileBootsWithMaxStarter() throws Exception {
        try (CafeMaxApiStub stub = CafeMaxApiStub.start()) {
            runner.withPropertyValues(
                            "spring.profiles.active=max",
                            "loom.max.enabled=true",
                            "loom.max.token=test-token",
                            "loom.max.mode=polling",
                            "loom.max.base-url=" + stub.baseUrl())
                    .run(context -> {
                        assertThat(context).hasSingleBean(MaxAdapter.class);
                        assertThat(context).doesNotHaveBean(CliScenarioRunner.class);
                        assertThat(context).doesNotHaveBean(TelegramScenarioRunner.class);
                        assertThat(context).hasSingleBean(ScenarioEngineFactory.class);
                    });
        }
    }
}
