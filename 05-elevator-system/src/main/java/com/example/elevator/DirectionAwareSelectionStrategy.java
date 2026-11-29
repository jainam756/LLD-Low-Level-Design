package com.example.elevator;

import java.util.Comparator;
import java.util.List;

/**
 * A basic direction-first heuristic: compatible moving cars, then idle cars,
 * then cars requiring a direction change. Not an optimal ETA predictor.
 */
public final class DirectionAwareSelectionStrategy implements ElevatorSelectionStrategy {
    @Override
    public ElevatorHandler selectElevator(List<ElevatorHandler> handlers, ExternalRequest request) {
        if (handlers.isEmpty()) throw new IllegalStateException("No elevators available");
        return handlers.stream().min(Comparator
                .comparingInt((ElevatorHandler h) -> score(h, request))
                .thenComparingInt(h -> h.getElevator().getId()))
                .orElseThrow();
    }

    private int score(ElevatorHandler handler, ExternalRequest request) {
        Elevator car = handler.getElevator();
        Direction direction = car.getDirection();
        int distance = Math.abs(car.getCurrentFloor() - request.sourceFloor());
        boolean ahead = direction == Direction.UP
                ? request.sourceFloor() >= car.getCurrentFloor()
                : request.sourceFloor() <= car.getCurrentFloor();
        boolean compatible = direction != Direction.IDLE
                && direction == request.requestedDirection() && ahead;
        int penalty = compatible ? 0 : direction == Direction.IDLE ? 20 : 100;
        return penalty + distance + handler.pendingCount();
    }
}
