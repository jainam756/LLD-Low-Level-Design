package com.example.elevator;

import java.util.List;

/** Snapshot returned after a single simulation step. */
public record TickResult(int elevatorId, int floor, Direction direction,
                         DoorState doorState, List<Stop> servedStops) {
    public TickResult {
        servedStops = List.copyOf(servedStops);
    }

    public boolean stoppedForRequest() {
        return !servedStops.isEmpty();
    }
}
