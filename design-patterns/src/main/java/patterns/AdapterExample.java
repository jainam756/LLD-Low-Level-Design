package patterns;

import java.math.BigDecimal;

public final class AdapterExample {
    interface PaymentGateway {
        String charge(int amountInPaise);
    }

    static final class VendorClient {
        String createPayment(String currency, BigDecimal majorUnits) {
            return "Captured " + currency + " " + majorUnits;
        }
    }

    record VendorPaymentAdapter(VendorClient client) implements PaymentGateway {
        public String charge(int amountInPaise) {
            return client.createPayment("INR", BigDecimal.valueOf(amountInPaise, 2));
        }
    }

    public static void main(String[] args) {
        PaymentGateway gateway = new VendorPaymentAdapter(new VendorClient());
        System.out.println(gateway.charge(12550)); // Captured INR 125.50
    }
}
