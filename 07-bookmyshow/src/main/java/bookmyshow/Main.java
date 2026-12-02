package bookmyshow;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import bookmyshow.BookingService.CapturedPayment;
import bookmyshow.Cinema.Movie;
import bookmyshow.Cinema.Screen;
import bookmyshow.Cinema.Seat;
import bookmyshow.Cinema.Theatre;

public final class Main {
    public static void main(String[] args) throws Exception {
        var clock = new DemoClock();
        var holdDuration = Duration.ofMinutes(5);
        var a7 = new Seat("A7", "A", 7);
        var a8 = new Seat("A8", "A", 8);
        var screen = new Screen("screen-1", List.of(a7, a8));
        var theatre = new Theatre("Central Cinema", "Mumbai", List.of(screen));
        var movie = new Movie("movie-1", "A Night at the Cinema");
        var afternoon = new Show("afternoon", movie, screen, clock.instant().plusSeconds(3600), clock);
        var evening = new Show("evening", movie, screen, clock.instant().plusSeconds(18000), clock);

        var refunds = new HashSet<String>();
        var notifications = new AtomicInteger();
        var refundCalls = new AtomicInteger();
        var service = new BookingService(List.of(afternoon, evening), holdDuration,
                (paymentId, key) -> {
                    refundCalls.incrementAndGet();
                    refunds.add(key);
                },
                booking -> notifications.incrementAndGet());

        System.out.println(theatre.city() + " / " + theatre.name() + " / " + movie.title());

        var firstHold = service.holdSeats(afternoon.id(), "user-1", List.of("A8")).orElseThrow();
        check(service.holdSeats(afternoon.id(), "user-2", List.of("A7", "A8")).isEmpty(),
                "A group hold must fail if any seat is held");
        check(afternoon.seatAvailability().get(a7) == Show.SeatStatus.AVAILABLE,
                "A failed group hold leaves A7 available");

        clock.now = clock.now.plus(holdDuration);
        var secondHold = service.holdSeats(afternoon.id(), "user-2", List.of("A7", "A8"))
                .orElseThrow();
        var latePayment = new CapturedPayment("P1", afternoon.id(), "user-1", firstHold.id());
        check(service.confirmBooking(latePayment) == BookingOutcome.Refund.COMPLETED,
                "Expired payment should be refunded");
        check(service.confirmBooking(latePayment) == BookingOutcome.Refund.COMPLETED
                && refundCalls.get() == 1 && refunds.equals(Set.of("full-refund-P1")),
                "Duplicate late payment should return the refund outcome");
        check(afternoon.seatAvailability().get(a8) == Show.SeatStatus.HELD,
                "Late payment leaves the new hold in place");

        var payment = new CapturedPayment("P2", afternoon.id(), "user-2", secondHold.id());
        var executor = Executors.newFixedThreadPool(2);
        try {
            var barrier = new CyclicBarrier(2);
            var first = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return service.confirmBooking(payment);
            });
            var duplicate = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return service.confirmBooking(payment);
            });
            var outcome = first.get(5, TimeUnit.SECONDS);
            check(outcome instanceof BookingOutcome.Confirmed booking
                    && booking.seatIds().equals(List.of("A7", "A8"))
                    && outcome.equals(duplicate.get(5, TimeUnit.SECONDS))
                    && notifications.get() == 1, "Concurrent callbacks should create one booking");
        } finally {
            executor.shutdownNow();
        }

        check(afternoon.seatAvailability().values().stream().allMatch(s -> s == Show.SeatStatus.BOOKED),
                "Confirmation books the entire group");
        check(evening.seatAvailability().get(a7) == Show.SeatStatus.AVAILABLE,
                "The evening show has independent availability");
        System.out.println("Verified group holds, expiry, refunds, duplicate callbacks, and show isolation.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private static final class DemoClock extends Clock {
        private Instant now = Instant.parse("2026-12-02T09:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
