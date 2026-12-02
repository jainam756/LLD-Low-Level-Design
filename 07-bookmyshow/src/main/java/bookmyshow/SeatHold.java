package bookmyshow;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SeatHold(UUID id, String userId, List<String> seatIds, Instant expiresAt) {
    public SeatHold {
        seatIds = List.copyOf(seatIds);
    }

    boolean isActiveAt(Instant now) {
        return now.isBefore(expiresAt);
    }
}
