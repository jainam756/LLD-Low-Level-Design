package patterns;

public final class StrategyExample {
    interface FeePolicy {
        int feeInRupees(int hours);
    }

    record HourlyFee(int hourlyRate) implements FeePolicy {
        public int feeInRupees(int hours) {
            return hours * hourlyRate;
        }
    }

    record FlatFee(int rate) implements FeePolicy {
        public int feeInRupees(int hours) {
            return rate;
        }
    }

    record ParkingCheckout(FeePolicy policy) {
        int totalInRupees(int hours) {
            return policy.feeInRupees(hours);
        }
    }

    public static void main(String[] args) {
        System.out.println(new ParkingCheckout(new HourlyFee(30)).totalInRupees(3)); // 90
        System.out.println(new ParkingCheckout(new FlatFee(70)).totalInRupees(3));    // 70
    }
}
