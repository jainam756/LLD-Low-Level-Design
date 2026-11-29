package com.example.elevator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Building-level coordinator; does not personally own elevator stop queues. */
public final class ElevatorManager {
    private final Map<Integer, ElevatorHandler> byId;
    private final List<ElevatorHandler> handlers;
    private final ElevatorSelectionStrategy strategy;
    private final int minFloor;
    private final int maxFloor;

    public ElevatorManager(List<Elevator> elevators, ElevatorSelectionStrategy strategy) {
        if (elevators == null || elevators.isEmpty() || strategy == null) {
            throw new IllegalArgumentException("Elevators and selection strategy are required");
        }
        this.strategy = strategy;
        this.minFloor = elevators.get(0).getMinFloor();
        this.maxFloor = elevators.get(0).getMaxFloor();
        this.byId = new HashMap<>();
        List<ElevatorHandler> temp = new ArrayList<>();
        for (Elevator elevator : elevators) {
            if (elevator.getMinFloor() != minFloor || elevator.getMaxFloor() != maxFloor) {
                throw new IllegalArgumentException("All elevators must serve the same floor range");
            }
            ElevatorHandler handler = new ElevatorHandler(elevator);
            if (byId.putIfAbsent(elevator.getId(), handler) != null) {
                throw new IllegalArgumentException("Duplicate elevator ID: " + elevator.getId());
            }
            temp.add(handler);
        }
        this.handlers = List.copyOf(temp);
    }

    /** Returns the ID of the elevator assigned to this hall call. */
    public int requestElevator(ExternalRequest request) {
        validateExternalRequest(request);
        ElevatorHandler selected = strategy.selectElevator(handlers, request);
        selected.addExternalRequest(request);
        return selected.getElevator().getId();
    }

    /** Press a button inside a known elevator (no assignment strategy). */
    public void selectDestination(int elevatorId, int floor) {
        getHandler(elevatorId).addInternalRequest(floor);
    }

    public ElevatorHandler getHandler(int elevatorId) {
        ElevatorHandler handler = byId.get(elevatorId);
        if (handler == null) throw new IllegalArgumentException("Unknown elevator: " + elevatorId);
        return handler;
    }

    /** Advance every elevator by one tick; real systems would use event loops/sensors. */
    public List<TickResult> tickAll() {
        return handlers.stream().map(ElevatorHandler::tick).toList();
    }

    private void validateExternalRequest(ExternalRequest request) {
        if (request == null) throw new IllegalArgumentException("Request is required");
        int floor = request.sourceFloor();
        if (floor < minFloor || floor > maxFloor
                || (floor == minFloor && request.requestedDirection() == Direction.DOWN)
                || (floor == maxFloor && request.requestedDirection() == Direction.UP)) {
            throw new IllegalArgumentException("Invalid hall button for floor " + floor);
        }
    }
}
