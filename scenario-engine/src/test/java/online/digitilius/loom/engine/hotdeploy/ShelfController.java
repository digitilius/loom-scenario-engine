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

package online.digitilius.loom.engine.hotdeploy;

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.ScenarioLoad;
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.load.LoaderContext;

import java.util.Map;

public class ShelfController {

    public static final ContextKey<String> SHELF = ContextKey.scenario("hotdeploy.shelf", String.class);

    private final String token;

    public ShelfController(String token) {
        this.token = token;
    }

    @Action("answer")
    public ControllerResult answer() {
        return ControllerResult.stay();
    }

    @ScenarioLoad("shelf")
    public Map<String, Object> load(LoaderContext context) {
        return Map.of("item", token);
    }
}
