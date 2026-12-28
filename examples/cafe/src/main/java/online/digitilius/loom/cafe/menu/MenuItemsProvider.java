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
@ChoiceSource("menu-items")
public class MenuItemsProvider implements ChoiceProvider {

    private final MenuCatalog catalog;

    public MenuItemsProvider(MenuCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public List<ChoiceOption> getOptions(ChoiceProviderContext context) {
        List<MenuItem> items = catalog.itemsIn(context.scenarioContext().getString("order.category"));
        int pageSize = context.pageSize();
        if (pageSize <= 0) {
            return options(items);
        }
        int from = Math.min(context.page() * pageSize, items.size());
        int to = Math.min(from + pageSize, items.size());
        return options(items.subList(from, to));
    }

    @Override
    public long count(ChoiceProviderContext context) {
        return catalog.itemsIn(context.scenarioContext().getString("order.category")).size();
    }

    private static List<ChoiceOption> options(List<MenuItem> items) {
        return items.stream()
                .map(item -> new ChoiceOption(item.id(), null, item.title() + " — " + item.price() + " ₽"))
                .toList();
    }
}
