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

package online.digitilius.loom.cafe.menu;

import online.digitilius.loom.engine.annotation.ChoiceSource;
import online.digitilius.loom.engine.choice.ChoiceProvider;
import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.model.ChoiceOption;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ChoiceSource("menu-categories")
public class MenuCategoriesProvider implements ChoiceProvider {

    private final MenuCatalog catalog;

    public MenuCategoriesProvider(MenuCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public List<ChoiceOption> getOptions(ChoiceProviderContext context) {
        return catalog.categories().stream()
                .map(category -> new ChoiceOption(category.id(), null, category.title()))
                .toList();
    }

    @Override
    public long count(ChoiceProviderContext context) {
        return catalog.categories().size();
    }
}
