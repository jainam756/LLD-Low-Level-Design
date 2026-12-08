package patterns;

public final class StateExample {
    interface State {
        String insertCoin(Machine machine);
        String dispense(Machine machine);
    }

    static final class Idle implements State {
        public String insertCoin(Machine machine) {
            machine.state = new Paid();
            return "Coin accepted";
        }

        public String dispense(Machine machine) {
            return "Insert a coin first";
        }
    }

    static final class Paid implements State {
        public String insertCoin(Machine machine) {
            return "Already paid";
        }

        public String dispense(Machine machine) {
            machine.state = new Idle();
            return "Item dispensed";
        }
    }

    static final class Machine {
        private State state = new Idle();

        String insertCoin() {
            return state.insertCoin(this);
        }

        String dispense() {
            return state.dispense(this);
        }
    }

    public static void main(String[] args) {
        var machine = new Machine();
        System.out.println(machine.dispense());
        System.out.println(machine.insertCoin());
        System.out.println(machine.dispense());
        System.out.println(machine.dispense());
    }
}
