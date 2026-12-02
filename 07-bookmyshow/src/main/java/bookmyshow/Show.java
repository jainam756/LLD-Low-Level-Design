package bookmyshow;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import bookmyshow.Cinema.Movie;
import bookmyshow.Cinema.Screen;
import bookmyshow.Cinema.Seat;

public final class Show {
    public enum SeatStatus { AVAILABLE, HELD, BOOKED }

    private static final class ShowSeat {
        private final Seat seat;
        private SeatStatus status = SeatStatus.AVAILABLE;
        private UUID currentHoldId;

        private ShowSeat(Seat seat) {
            this.seat = seat;
        }
    }

    record Decision(BookingOutcome outcome, boolean bookingCreated) {}

    private final String id;
    private final Movie movie;
    private final Screen screen;
    private final Instant startTime;
    private final Clock clock;
    private final Object seatLock = new Object();
    private final Map<String, ShowSeat> seatsById = new LinkedHashMap<>();
    private final Map<UUID, SeatHold> holdsById = new HashMap<>();
    private final Map<String, BookingOutcome> outcomesByPaymentId = new HashMap<>();

    public Show(String id, Movie movie, Screen screen, Instant startTime, Clock clock) {
        this.id = Objects.requireNonNull(id);
        this.movie = Objects.requireNonNull(movie);
        this.screen = Objects.requireNonNull(screen);
        this.startTime = Objects.requireNonNull(startTime);
        this.clock = Objects.requireNonNull(clock);
        for (Seat seat : screen.seats()) {
            if (seatsById.putIfAbsent(seat.id(), new ShowSeat(seat)) != null) {
                throw new IllegalArgumentException("Duplicate seat: " + seat.id());
            }
        }
    }

    public String id() { return id; }
    public Movie movie() { return movie; }
    public Screen screen() { return screen; }
    public Instant startTime() { return startTime; }

    Optional<SeatHold> holdSeats(String userId, List<String> seatIds, Duration duration) {
        Objects.requireNonNull(userId);
        List<String> requested = List.copyOf(seatIds);
        if (requested.isEmpty() || new HashSet<>(requested).size() != requested.size()) {
            throw new IllegalArgumentException("Supply at least one seat ID and no duplicates");
        }

        synchronized (seatLock) {
            Instant now = clock.instant();
            var selected = requested.stream().map(this::requireSeat).toList();
            if (selected.stream().anyMatch(seat -> statusAt(seat, now) != SeatStatus.AVAILABLE)) {
                return Optional.empty();
            }

            SeatHold hold = new SeatHold(UUID.randomUUID(), userId, requested, now.plus(duration));
            holdsById.put(hold.id(), hold);
            for (ShowSeat seat : selected) {
                seat.status = SeatStatus.HELD;
                seat.currentHoldId = hold.id();
            }
            return Optional.of(hold);
        }
    }

    public Map<Seat, SeatStatus> seatAvailability() {
        synchronized (seatLock) {
            Instant now = clock.instant();
            Map<Seat, SeatStatus> availability = new LinkedHashMap<>();
            for (ShowSeat seat : seatsById.values()) {
                availability.put(seat.seat, statusAt(seat, now));
            }
            return Map.copyOf(availability);
        }
    }

    Decision confirmBooking(String paymentId, String userId, UUID holdId) {
        synchronized (seatLock) {
            BookingOutcome existing = outcomesByPaymentId.get(paymentId);
            if (existing != null) {
                return new Decision(existing, false);
            }

            SeatHold hold = holdsById.get(holdId);
            if (hold == null || !hold.userId().equals(userId) || !hold.isActiveAt(clock.instant())
                    || !hold.seatIds().stream().allMatch(seatId -> belongsToHold(seatId, holdId))) {
                outcomesByPaymentId.put(paymentId, BookingOutcome.Refund.PENDING);
                return new Decision(BookingOutcome.Refund.PENDING, false);
            }

            var booking = new BookingOutcome.Confirmed(UUID.randomUUID(), id, userId, hold.seatIds());
            for (String seatId : hold.seatIds()) {
                ShowSeat seat = seatsById.get(seatId);
                seat.status = SeatStatus.BOOKED;
                seat.currentHoldId = null;
            }
            outcomesByPaymentId.put(paymentId, booking);
            return new Decision(booking, true);
        }
    }

    void completeRefund(String paymentId) {
        synchronized (seatLock) {
            outcomesByPaymentId.replace(paymentId, BookingOutcome.Refund.PENDING,
                    BookingOutcome.Refund.COMPLETED);
        }
    }

    private ShowSeat requireSeat(String seatId) {
        ShowSeat seat = seatsById.get(seatId);
        if (seat == null) {
            throw new IllegalArgumentException("Unknown seat: " + seatId);
        }
        return seat;
    }

    private SeatStatus statusAt(ShowSeat seat, Instant now) {
        if (seat.status == SeatStatus.HELD && !holdsById.get(seat.currentHoldId).isActiveAt(now)) {
            return SeatStatus.AVAILABLE;
        }
        return seat.status;
    }

    private boolean belongsToHold(String seatId, UUID holdId) {
        ShowSeat seat = seatsById.get(seatId);
        return seat.status == SeatStatus.HELD && holdId.equals(seat.currentHoldId);
    }
}
