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

package online.digitilius.loom.engine.model;

import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.List;

public record ChoicePaginationRender(
        String firstLabel,
        String prevLabel,
        String nextLabel,
        String lastLabel,
        String inactiveLabel,
        boolean prevEnabled,
        boolean nextEnabled,
        List<TextStyle> firstFormat,
        List<TextStyle> prevFormat,
        List<TextStyle> nextFormat,
        List<TextStyle> lastFormat,
        List<TextStyle> inactiveFormat) {

    public ChoicePaginationRender {
        firstFormat = firstFormat == null ? List.of() : List.copyOf(firstFormat);
        prevFormat = prevFormat == null ? List.of() : List.copyOf(prevFormat);
        nextFormat = nextFormat == null ? List.of() : List.copyOf(nextFormat);
        lastFormat = lastFormat == null ? List.of() : List.copyOf(lastFormat);
        inactiveFormat = inactiveFormat == null ? List.of() : List.copyOf(inactiveFormat);
    }

    public ChoicePaginationRender(
            String firstLabel,
            String prevLabel,
            String nextLabel,
            String lastLabel,
            String inactiveLabel,
            boolean prevEnabled,
            boolean nextEnabled
    ) {
        this(firstLabel, prevLabel, nextLabel, lastLabel, inactiveLabel, prevEnabled, nextEnabled,
                List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
