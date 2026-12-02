package bookmyshow;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class BookingService {
    @FunctionalInterface
    public interface PaymentGateway {
        // Repeated requests with the same key must issue at most one refund.
        void refundPayment(String paymentId, String idempotencyKey);
    }

    @FunctionalInterface
    public interface NotificationService {
        void bookingConfirmed(BookingOutcome.Confirmed booking);
    }

    // A trusted payment integration resolves these fields from the original checkout.
    public record CapturedPayment(String id, String showId, String userId, UUID holdId) {
        public CapturedPayment {
            Objects.requireNonNull(id);
            Objects.requireNonNull(showId);
            Objects.requireNonNull(userId);
            Objects.requireNonNull(holdId);
        }
    }

    private final Map<String, Show> showsById;
    private final Duration holdDuration;
    private final PaymentGateway payments;
    private final NotificationService notifications;

    public BookingService(Collection<Show> shows, Duration holdDuration,
                          PaymentGateway payments, NotificationService notifications) {
        if (holdDuration.isNegative() || holdDuration.isZero()) {
            throw new IllegalArgumentException("Hold duration must be positive");
        }
        this.showsById = shows.stream().collect(Collectors.toUnmodifiableMap(Show::id, Function.identity()));
        this.holdDuration = holdDuration;
        this.payments = Objects.requireNonNull(payments);
        this.notifications = Objects.requireNonNull(notifications);
    }

    public Optional<SeatHold> holdSeats(String showId, String userId, List<String> seatIds) {
        return requireShow(showId).holdSeats(userId, seatIds, holdDuration);
    }

    public BookingOutcome confirmBooking(CapturedPayment payment) {
        Show show = requireShow(payment.showId());
        Show.Decision decision = show.confirmBooking(payment.id(), payment.userId(), payment.holdId());

        if (decision.outcome() == BookingOutcome.Refund.PENDING) {
            payments.refundPayment(payment.id(), "full-refund-" + payment.id());
            show.completeRefund(payment.id());
            return BookingOutcome.Refund.COMPLETED;
        }

        if (decision.bookingCreated() && decision.outcome() instanceof BookingOutcome.Confirmed booking) {
            notifications.bookingConfirmed(booking);
        }
        return decision.outcome();
    }

    private Show requireShow(String showId) {
        Show show = showsById.get(showId);
        if (show == null) {
            throw new IllegalArgumentException("Unknown show: " + showId);
        }
        return show;
    }
}
