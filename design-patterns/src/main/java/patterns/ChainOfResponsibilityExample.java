package patterns;

public final class ChainOfResponsibilityExample {
    record Request(boolean signedIn, boolean hasSeatSelection) {}

    interface Handler {
        String handle(Request request);
    }

    record RequireSignIn(Handler next) implements Handler {
        public String handle(Request request) {
            if (!request.signedIn()) {
                return "401 Sign in first";
            }
            return next.handle(request);
        }
    }

    record RequireSeats(Handler next) implements Handler {
        public String handle(Request request) {
            if (!request.hasSeatSelection()) {
                return "400 Select at least one seat";
            }
            return next.handle(request);
        }
    }

    public static void main(String[] args) {
        Handler checkout = new RequireSignIn(new RequireSeats(request -> "200 Continue to checkout"));
        System.out.println(checkout.handle(new Request(false, true)));
        System.out.println(checkout.handle(new Request(true, false)));
        System.out.println(checkout.handle(new Request(true, true)));
    }
}
