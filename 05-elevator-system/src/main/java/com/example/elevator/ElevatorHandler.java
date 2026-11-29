package com.example.elevator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Owns an individual elevator's two directional heaps and advances its simulation.
 *
 * The heaps contain Stops rather than plain floor integers: a DOWN hall call on floor 6
 * must not accidentally be served while the elevator is travelling UP through floor 6.
 *
 * This is a deliberately small, single-threaded SCAN-like scheduler, not a real
 * hardware controller. O(n) scans are acceptable for the small number of stops.
 */
public final class ElevatorHandler {
    private final Elevator elevator;
    private final PriorityQueue<Stop> upStops = new PriorityQueue<>(
            Comparator.comparingInt(Stop::floor));
    private final PriorityQueue<Stop> downStops = new PriorityQueue<>(
            Comparator.comparingInt(Stop::floor).reversed());
    private final Set<Stop> pending = new HashSet<>();

    public ElevatorHandler(Elevator elevator) {
        if (elevator == null) throw new IllegalArgumentException("Elevator is required");
        this.elevator = elevator;
    }

    public Elevator getElevator() { return elevator; }
    public int pendingCount() { return pending.size(); }
    public List<Stop> pendingStops() { return List.copyOf(pending); }

    /** Cabin button: no elevator-selection strategy is needed. */
    public void addInternalRequest(int destinationFloor) {
        validateFloor(destinationFloor);
        int current = elevator.getCurrentFloor();
        Stop stop = Stop.internal(destinationFloor);
        if (destinationFloor >= current) {
            enqueue(upStops, stop);
        } else {
            enqueue(downStops, stop);
        }
    }

    /** Hall button: the manager assigns the elevator first, then invokes this method. */
    public void addExternalRequest(ExternalRequest request) {
        if (request == null) throw new IllegalArgumentException("Request is required");
        validateFloor(request.sourceFloor());
        if (request.sourceFloor() == elevator.getMaxFloor()
                && request.requestedDirection() == Direction.UP) {
            throw new IllegalArgumentException("No UP button on top floor");
        }
        if (request.sourceFloor() == elevator.getMinFloor()
                && request.requestedDirection() == Direction.DOWN) {
            throw new IllegalArgumentException("No DOWN button on bottom floor");
        }

        Stop stop = Stop.pickup(request);
        int source = request.sourceFloor();
        int current = elevator.getCurrentFloor();
        Direction travel = elevator.getDirection();

        if (travel == Direction.IDLE) {
            // Travel towards the pickup; passenger's desired direction applies AFTER boarding.
            enqueue(source >= current ? upStops : downStops, stop);
        } else if (travel == Direction.UP) {
            if (source < current) {
                enqueue(downStops, stop); // Already passed; handle on a later sweep.
            } else if (request.requestedDirection() == Direction.UP
                    || !hasStopBeyond(upStops, source, Direction.UP)) {
                // Compatible, or we must travel UP to reach a terminal DOWN pickup.
                enqueue(upStops, stop);
            } else {
                enqueue(downStops, stop); // Pick up on the return DOWN sweep.
            }
        } else {
            if (source > current) {
                enqueue(upStops, stop); // Already passed; handle on a later sweep.
            } else if (request.requestedDirection() == Direction.DOWN
                    || !hasStopBeyond(downStops, source, Direction.DOWN)) {
                enqueue(downStops, stop);
            } else {
                enqueue(upStops, stop); // Pick up on the return UP sweep.
            }
        }
    }

    /**
     * One non-blocking simulation tick:
     * - If doors are open, close them (requests may arrive between ticks).
     * - Otherwise choose movement, step one floor, and serve eligible requests.
     */
    public TickResult tick() {
        if (elevator.getDoorState() == DoorState.OPEN) {
            elevator.closeDoors();
            return snapshot(List.of());
        }
        if (pending.isEmpty()) {
            elevator.setDirection(Direction.IDLE);
            return snapshot(List.of());
        }

        // If a passenger presses a button at the current floor during the door
        // window, serve eligible requests before deciding to reverse direction.
        // In particular, a new UP request at the upward turnaround is not
        // discarded merely because DOWN stops are waiting elsewhere.
        if (elevator.getDirection() != Direction.IDLE) {
            List<Stop> atTurnaround = serveAtCurrentFloor(elevator.getDirection());
            if (!atTurnaround.isEmpty()) return snapshot(atTurnaround);
        }

        Direction movement = chooseTravelDirection();
        elevator.setDirection(movement);

        // Handle a button pressed at the current floor before moving away.
        List<Stop> served = serveAtCurrentFloor(movement);
        if (!served.isEmpty()) return snapshot(served);

        if (movement == Direction.IDLE) {
            throw new IllegalStateException("Pending stops exist but no movement is possible");
        }
        elevator.moveOneFloor();
        return snapshot(serveAtCurrentFloor(movement));
    }

    private void enqueue(PriorityQueue<Stop> heap, Stop stop) {
        if (pending.add(stop)) heap.offer(stop); // Deduplicate identical button presses.
    }

    private void validateFloor(int floor) {
        if (floor < elevator.getMinFloor() || floor > elevator.getMaxFloor()) {
            throw new IllegalArgumentException("Floor " + floor + " is outside building range");
        }
    }

    private boolean hasStopBeyond(PriorityQueue<Stop> heap, int floor, Direction direction) {
        return heap.stream().anyMatch(stop -> direction == Direction.UP
                ? stop.floor() > floor : stop.floor() < floor);
    }

    private boolean hasPendingBeyond(int floor, Direction direction) {
        return pending.stream().anyMatch(stop -> direction == Direction.UP
                ? stop.floor() > floor : stop.floor() < floor);
    }

    private boolean anyAtCurrentFloor() {
        return pending.stream().anyMatch(stop -> stop.floor() == elevator.getCurrentFloor());
    }

    private boolean currentPickup(Direction direction) {
        int current = elevator.getCurrentFloor();
        return pending.stream().anyMatch(stop -> stop.floor() == current
                && stop.type() == StopType.EXTERNAL_PICKUP
                && stop.requestedDirection() == direction);
    }

    /**
     * Prefer continuing the current sweep when directional stops remain ahead.
     * If all stops in that direction have been processed, reverse or reposition.
     * A hall call behind us may require travelling towards its floor before pickup.
     */
    private Direction chooseTravelDirection() {
        int current = elevator.getCurrentFloor();
        Direction old = elevator.getDirection();
        boolean upAhead = hasStopBeyond(upStops, current, Direction.UP);
        boolean downBelow = hasStopBeyond(downStops, current, Direction.DOWN);

        if (old == Direction.UP) {
            if (upAhead) return Direction.UP;
            if (downBelow) return Direction.DOWN;
            if (currentPickup(Direction.DOWN)) return Direction.DOWN;
            if (anyAtCurrentFloor()) return Direction.UP;
        } else if (old == Direction.DOWN) {
            if (downBelow) return Direction.DOWN;
            if (upAhead) return Direction.UP;
            if (currentPickup(Direction.UP)) return Direction.UP;
            if (anyAtCurrentFloor()) return Direction.DOWN;
        } else if (anyAtCurrentFloor()) {
            Stop onFloor = pending.stream()
                    .filter(stop -> stop.floor() == current)
                    .findFirst().orElseThrow();
            return onFloor.type() == StopType.EXTERNAL_PICKUP
                    ? onFloor.requestedDirection() : Direction.IDLE;
        }

        // Repositioning case: a pending pickup is behind the old sweep or a
        // terminal pickup lies ahead in what was originally the opposite heap.
        Stop closest = pending.stream().min(Comparator
                .comparingInt((Stop stop) -> Math.abs(stop.floor() - current))
                .thenComparingInt(Stop::floor)).orElseThrow();
        if (closest.floor() > current) return Direction.UP;
        if (closest.floor() < current) return Direction.DOWN;
        return closest.type() == StopType.EXTERNAL_PICKUP
                ? closest.requestedDirection() : Direction.IDLE;
    }

    private List<Stop> serveAtCurrentFloor(Direction travel) {
        int floor = elevator.getCurrentFloor();
        List<Stop> served = new ArrayList<>();
        // Snapshot prevents modification while iterating the pending set.
        for (Stop stop : List.copyOf(pending)) {
            if (stop.floor() != floor) continue;
            if (stop.type() == StopType.INTERNAL_DESTINATION
                    || travel == Direction.IDLE
                    || stop.requestedDirection() == travel
                    || !hasPendingBeyond(floor, travel)) {
                served.add(stop);
            }
        }
        if (served.isEmpty()) return served;
        for (Stop stop : served) {
            pending.remove(stop);
            upStops.remove(stop);
            downStops.remove(stop);
        }
        elevator.openDoors();
        return served;
    }

    private TickResult snapshot(List<Stop> served) {
        return new TickResult(elevator.getId(), elevator.getCurrentFloor(),
                elevator.getDirection(), elevator.getDoorState(), served);
    }
}
