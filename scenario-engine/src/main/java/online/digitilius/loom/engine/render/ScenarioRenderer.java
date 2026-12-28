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

package online.digitilius.loom.engine.render;

import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.action.ScenarioAction;

import java.io.IOException;

/**
 * Blocking renderer SPI used by {@link online.digitilius.loom.engine.engine.ScenarioEngine#run}.
 */
public interface ScenarioRenderer {

    /**
     * Determines whether a previously stored scenario should be resumed.
     */
    ResumeDecision promptResume() throws IOException;

    /**
     * Reads free-form input for the displayed model.
     */
    String readInput(RenderModel model) throws IOException;

    /**
     * Reads a selected choice value for the displayed model.
     */
    String readChoice(RenderModel model) throws IOException;

    /**
     * Reads an action selected for the displayed model.
     */
    ScenarioAction readAction(RenderModel model) throws IOException;

    /**
     * Displays a channel-neutral render model.
     */
    void display(RenderModel model) throws IOException;
}
