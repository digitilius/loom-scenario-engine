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

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class MenuCatalog {

    public static final List<MenuCategory> CATEGORIES = List.of(
            new MenuCategory("drinks", "Напитки"),
            new MenuCategory("food", "Еда"),
            new MenuCategory("dessert", "Десерты")
    );

    private static final List<MenuItem> ITEMS = List.of(
            new MenuItem("espresso", "drinks", "Эспрессо", 150, "Короткий и крепкий."),
            new MenuItem("americano", "drinks", "Американо", 180, "Эспрессо с горячей водой."),
            new MenuItem("latte", "drinks", "Латте", 220, "Молоко и эспрессо."),
            new MenuItem("cappuccino", "drinks", "Капучино", 220, "Пышная молочная пена."),
            new MenuItem("flat-white", "drinks", "Флэт уайт", 230, "Двойной эспрессо и молоко."),
            new MenuItem("tea", "drinks", "Чай", 140, "Чёрный или зелёный."),
            new MenuItem("cocoa", "drinks", "Какао", 200, "Горячий шоколад с молоком."),
            new MenuItem("croissant", "food", "Круассан", 170, "Слоёный, к кофе."),
            new MenuItem("sandwich", "food", "Сэндвич", 290, "Хлеб, сыр, овощи."),
            new MenuItem("soup", "food", "Суп дня", 250, "Меняется по настроению кухни."),
            new MenuItem("salad", "food", "Салат", 270, "Сезонные овощи."),
            new MenuItem("pasta", "food", "Паста", 340, "Сливочный соус."),
            new MenuItem("burger", "food", "Бургер", 390, "Булка, котлета, соус."),
            new MenuItem("cheesecake", "dessert", "Чизкейк", 260, "Нью-йорк, ягодный топпинг."),
            new MenuItem("brownie", "dessert", "Брауни", 210, "Шоколадный, тёплый."),
            new MenuItem("ice-cream", "dessert", "Мороженое", 180, "Две ложки на выбор.")
    );

    private static final Map<String, MenuItem> BY_ID = ITEMS.stream()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(MenuItem::id, item -> item));

    public List<MenuCategory> categories() {
        return CATEGORIES;
    }

    public List<MenuItem> itemsIn(String category) {
        if (category == null || category.isBlank()) {
            return List.of();
        }
        return ITEMS.stream().filter(item -> category.equals(item.category())).toList();
    }

    public Optional<MenuItem> find(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(id));
    }

    public record MenuCategory(String id, String title) {
    }
}
