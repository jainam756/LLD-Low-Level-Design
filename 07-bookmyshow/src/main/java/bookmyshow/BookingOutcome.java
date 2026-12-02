package bookmyshow;

import java.util.List;
import java.util.UUID;

public sealed interface BookingOutcome {
    record Confirmed(UUID bookingId, String showId, String userId, List<String> seatIds)
            implements BookingOutcome {
        public Confirmed {
            seatIds = List.copyOf(seatIds);
        }
    }

    enum Refund implements BookingOutcome {
        PENDING, COMPLETED
    }
}
