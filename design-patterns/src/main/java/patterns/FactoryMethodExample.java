package patterns;

public final class FactoryMethodExample {
    interface ReceiptFormatter {
        String format(int totalInRupees);
    }

    static final class TextFormatter implements ReceiptFormatter {
        public String format(int totalInRupees) {
            return "Total: INR " + totalInRupees;
        }
    }

    static final class CsvFormatter implements ReceiptFormatter {
        public String format(int totalInRupees) {
            return "currency,total\nINR," + totalInRupees;
        }
    }

    abstract static class ReceiptExporter {
        final String export(int totalInRupees) {
            if (totalInRupees < 0) {
                throw new IllegalArgumentException("Receipt total must be nonnegative");
            }
            return createFormatter().format(totalInRupees);
        }

        protected abstract ReceiptFormatter createFormatter();
    }

    static final class TextExporter extends ReceiptExporter {
        protected ReceiptFormatter createFormatter() {
            return new TextFormatter();
        }
    }

    static final class CsvExporter extends ReceiptExporter {
        protected ReceiptFormatter createFormatter() {
            return new CsvFormatter();
        }
    }

    public static void main(String[] args) {
        System.out.println(new TextExporter().export(90));
        System.out.println(new CsvExporter().export(90));
    }
}
