/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.cafe.cart;

import online.digitilius.loom.cafe.menu.MenuCatalog;
import online.digitilius.loom.cafe.menu.MenuItem;
import online.digitilius.loom.engine.context.ScenarioContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

@Component
public class CartService {

    public static final String CART_JSON = "cart.json";
    public static final String CART_COUNT = "cart.count";
    public static final String CART_TOTAL = "cart.total";
    public static final String CART_SUMMARY = "cart.summary";

    private final MenuCatalog catalog;

    public CartService(MenuCatalog catalog) {
        this.catalog = catalog;
    }

    public CartSnapshot read(ScenarioContext context) {
        return decode(context == null ? null : context.getString(CART_JSON));
    }

    public CartSnapshot add(CartSnapshot cart, String itemId, long qty) {
        if (qty < 1) {
            return cart;
        }
        LinkedHashMap<String, Long> qtyById = copy(cart);
        qtyById.merge(itemId, qty, Long::sum);
        return snapshot(qtyById);
    }

    public CartSnapshot increment(CartSnapshot cart, String itemId) {
        return add(cart, itemId, 1);
    }

    public CartSnapshot decrement(CartSnapshot cart, String itemId) {
        LinkedHashMap<String, Long> qtyById = copy(cart);
        Long current = qtyById.get(itemId);
        if (current == null) {
            return cart;
        }
        if (current <= 1) {
            qtyById.remove(itemId);
        } else {
            qtyById.put(itemId, current - 1);
        }
        return snapshot(qtyById);
    }

    public CartSnapshot remove(CartSnapshot cart, String itemId) {
        LinkedHashMap<String, Long> qtyById = copy(cart);
        qtyById.remove(itemId);
        return snapshot(qtyById);
    }

    public CartSnapshot clear() {
        return snapshot(new LinkedHashMap<>());
    }

    public Map<String, Object> globalPatch(CartSnapshot cart) {
        return Map.of(
                CART_JSON, cart.encoded(),
                CART_COUNT, cart.count(),
                CART_TOTAL, cart.total(),
                CART_SUMMARY, cart.summary()
        );
    }

    private LinkedHashMap<String, Long> copy(CartSnapshot cart) {
        LinkedHashMap<String, Long> qtyById = new LinkedHashMap<>();
        for (CartLine line : cart.lines()) {
            qtyById.put(line.itemId(), line.qty());
        }
        return qtyById;
    }

    private CartSnapshot snapshot(LinkedHashMap<String, Long> qtyById) {
        List<CartLine> lines = new ArrayList<>();
        long count = 0;
        long total = 0;
        StringJoiner summary = new StringJoiner("\n");
        for (Map.Entry<String, Long> entry : qtyById.entrySet()) {
            MenuItem item = catalog.find(entry.getKey()).orElse(null);
            if (item == null) {
                continue;
            }
            long qty = entry.getValue();
            long lineTotal = item.price() * qty;
            lines.add(new CartLine(item.id(), item.title(), qty, item.price(), lineTotal));
            count += qty;
            total += lineTotal;
            summary.add(item.title() + " × " + qty + " = " + lineTotal + " ₽");
        }
        if (lines.isEmpty()) {
            summary.add("(пусто)");
        } else {
            summary.add("Итого: " + total + " ₽");
        }
        return new CartSnapshot(List.copyOf(lines), count, total, encode(qtyById), summary.toString());
    }

    private static String encode(Map<String, Long> qtyById) {
        StringJoiner joiner = new StringJoiner(",");
        qtyById.forEach((id, qty) -> joiner.add(id + ":" + qty));
        return joiner.toString();
    }

    private CartSnapshot decode(String raw) {
        LinkedHashMap<String, Long> qtyById = new LinkedHashMap<>();
        if (raw != null && !raw.isBlank()) {
            for (String part : raw.split(",")) {
                int colon = part.indexOf(':');
                if (colon <= 0 || colon == part.length() - 1) {
                    continue;
                }
                try {
                    qtyById.put(part.substring(0, colon), Long.parseLong(part.substring(colon + 1)));
                } catch (NumberFormatException ignored) {
                    // skip a broken fragment
                }
            }
        }
        return snapshot(qtyById);
    }

    public record CartLine(String itemId, String title, long qty, long unitPrice, long lineTotal) {
    }

    public record CartSnapshot(List<CartLine> lines, long count, long total, String encoded, String summary) {
        public boolean isEmpty() {
            return count <= 0;
        }
    }
}
