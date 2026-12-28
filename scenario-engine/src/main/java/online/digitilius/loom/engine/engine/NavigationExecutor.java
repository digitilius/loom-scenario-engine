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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
class NavigationExecutor {

    public void gotoStep(ScenarioStack stack, String stepId) {
        stack.top().setStepId(stepId);
        stack.top().clearStep();
    }

    public void call(ScenarioStack stack, String scenarioId, String startStepId, String parentStepId) {
        call(stack, scenarioId, startStepId, parentStepId, Map.of(), false);
    }

    public void call(
            ScenarioStack stack,
            String scenarioId,
            String startStepId,
            String parentStepId,
            Map<String, Object> initialContext,
            boolean headerInherit
    ) {
        ScenarioInstance child = new ScenarioInstance(
                scenarioId,
                startStepId,
                initialContext == null ? Map.of() : new HashMap<>(initialContext),
                parentStepId,
                headerInherit
        );
        stack.push(child);
    }

    public void exit(ScenarioStack stack) {
        if (stack.size() <= 1) {
            return;
        }
        ScenarioInstance child = stack.pop();
        ScenarioInstance parent = stack.top();
        if (child.callStepId() != null) {
            parent.setStepId(child.callStepId());
        }
    }

    public void complete(ScenarioStack stack) {
        if (stack.size() <= 1) {
            return;
        }
        ScenarioInstance child = stack.pop();
        ScenarioInstance parent = stack.top();
        if (child.callStepId() != null) {
            parent.setStepId(child.callStepId());
        }
    }

    public void goHome(ScenarioStack stack, String homeScenarioId, String homeStartStepId) {
        stack.clearFrames();
        stack.push(new ScenarioInstance(
                homeScenarioId,
                homeStartStepId,
                new HashMap<>(),
                null
        ));
    }
}
