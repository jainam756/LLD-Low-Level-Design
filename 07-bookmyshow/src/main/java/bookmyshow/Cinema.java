package bookmyshow;

import java.util.List;

public final class Cinema {
    private Cinema() {}

    public record Movie(String id, String title) {}

    public record Seat(String id, String row, int number) {}

    public record Screen(String id, List<Seat> seats) {
        public Screen {
            seats = List.copyOf(seats);
        }
    }

    public record Theatre(String name, String city, List<Screen> screens) {
        public Theatre {
            screens = List.copyOf(screens);
        }
    }
}
