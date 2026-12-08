package patterns;

import java.util.ArrayList;
import java.util.List;

public final class ObserverExample {
    record StockAvailable(String item) {}

    interface StockListener {
        void onAvailable(StockAvailable event);
    }

    static final class Inventory {
        private final String item;
        private final List<StockListener> listeners = new ArrayList<>();
        private int quantity;

        Inventory(String item) {
            this.item = item;
        }

        void subscribe(StockListener listener) {
            listeners.add(listener);
        }

        void restock(int units) {
            if (units <= 0) {
                throw new IllegalArgumentException("Supply a positive quantity");
            }
            boolean wasEmpty = quantity == 0;
            quantity = Math.addExact(quantity, units);
            if (wasEmpty) {
                var event = new StockAvailable(item);
                for (StockListener listener : List.copyOf(listeners)) {
                    listener.onAvailable(event);
                }
            }
        }
    }

    public static void main(String[] args) {
        var inventory = new Inventory("Keyboard");
        inventory.subscribe(event -> System.out.println("Email waitlist: " + event.item()));
        inventory.subscribe(event -> System.out.println("Update storefront: " + event.item()));
        inventory.restock(2);
        inventory.restock(1); // Already available, so no second event.
    }
}
