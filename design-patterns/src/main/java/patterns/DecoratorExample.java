package patterns;

public final class DecoratorExample {
    interface Coffee {
        String description();
        int priceInRupees();
    }

    static final class Espresso implements Coffee {
        public String description() {
            return "Espresso";
        }

        public int priceInRupees() {
            return 80;
        }
    }

    record WithMilk(Coffee coffee) implements Coffee {
        public String description() {
            return coffee.description() + ", milk";
        }

        public int priceInRupees() {
            return coffee.priceInRupees() + 20;
        }
    }

    record WithCaramel(Coffee coffee) implements Coffee {
        public String description() {
            return coffee.description() + ", caramel";
        }

        public int priceInRupees() {
            return coffee.priceInRupees() + 30;
        }
    }

    public static void main(String[] args) {
        Coffee order = new WithCaramel(new WithMilk(new Espresso()));
        System.out.println(order.description() + " = INR " + order.priceInRupees());
    }
}
