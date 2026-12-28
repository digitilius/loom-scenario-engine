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
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.controller.ControllerResult;

/**
 * Handler signature is illegal, so a hot deploy of this controller must not publish.
 */
public class BrokenShelfController {

    public static final ContextKey<String> KEY = ContextKey.step("hotdeploy.broken", String.class);

    @Action("answer")
    public ControllerResult answer(long raw) {
        return ControllerResult.stay();
    }
}
