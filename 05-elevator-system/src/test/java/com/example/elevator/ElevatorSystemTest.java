package com.example.elevator;

import java.util.ArrayList;
import java.util.List;

/** Dependency-free tests: java -cp out com.example.elevator.ElevatorSystemTest */
public final class ElevatorSystemTest {
    private static int assertions = 0;
    private ElevatorSystemTest() {}

    public static void main(String[] args) {
        testDirectionCompatibleElevatorSelected();
        testInternalIntermediateStopIsServedInOrder();
        testOppositeDirectionHallCallWaitsUntilReturn();
        testIdleElevatorCanTravelUpToPickUpDownPassenger();
        testNewUpwardRequestAtTurnaroundIsServedBeforeReversing();
        testOppositeDirectionPickupIsNotMadeOnWrongSweep();
        testOppositeHallCallRemainsPendingWhenInternalStopOpensDoors();
        testCurrentFloorRequestBeforeReversal();
        testInvalidFloorAndDuplicateRequests();
        System.out.println("All tests passed (" + assertions + " assertions).");
    }

    private static void testDirectionCompatibleElevatorSelected() {
        ElevatorManager manager = new ElevatorManager(List.of(
                new Elevator(1, 2, 0, 9), new Elevator(2, 6, 0, 9),
                new Elevator(3, 9, 0, 9)), new DirectionAwareSelectionStrategy());
        manager.selectDestination(1, 8);
        manager.tickAll(); // E1 is now moving UP on floor 3.
        eq(1, manager.requestElevator(new ExternalRequest(4, Direction.UP)),
                "Compatible moving elevator should be selected");
    }

    private static void testInternalIntermediateStopIsServedInOrder() {
        ElevatorHandler handler = handlerAt(2);
        handler.addInternalRequest(8);
        handler.tick(); // Moves to 3, direction UP.
        handler.addInternalRequest(5);
        List<Integer> stops = drainAndCollectFloors(handler, 30);
        eq(List.of(5, 8), stops, "Intermediate internal stop must be served first");
    }

    private static void testOppositeDirectionHallCallWaitsUntilReturn() {
        ElevatorHandler handler = handlerAt(3);
        handler.addInternalRequest(9);
        handler.tick(); // UP to 4
        handler.addInternalRequest(5);
        handler.addExternalRequest(new ExternalRequest(6, Direction.DOWN));
        List<TickResult> events = drainAndCollectEvents(handler, 40);
        eq(List.of(5, 9, 6), floorSequence(events),
                "DOWN hall call on floor 6 should wait until return from 9");
        isTrue(events.get(2).servedStops().stream().anyMatch(s ->
                s.type() == StopType.EXTERNAL_PICKUP && s.requestedDirection() == Direction.DOWN),
                "Served hall call must retain DOWN metadata");
    }

    private static void testIdleElevatorCanTravelUpToPickUpDownPassenger() {
        ElevatorHandler handler = handlerAt(5);
        handler.addExternalRequest(new ExternalRequest(8, Direction.DOWN));
        List<TickResult> events = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            TickResult result = handler.tick();
            if (result.stoppedForRequest()) {
                events.add(result);
                break;
            }
        }
        eq(8, events.get(0).floor(), "Idle elevator should reach pickup floor 8");
        eq(Direction.UP, events.get(0).direction(), "Approach to floor 8 travels UP");
        handler.addInternalRequest(2); // Passenger boards before doors close.
        events.addAll(drainAndCollectEvents(handler, 30));
        eq(List.of(8, 2), floorSequence(events), "Passenger's selected floor is served next");
    }

    private static void testNewUpwardRequestAtTurnaroundIsServedBeforeReversing() {
        // Use floors 0..10 so an UP destination above floor 9 is valid.
        ElevatorHandler other = new ElevatorHandler(new Elevator(1, 3, 0, 10));
        other.addInternalRequest(9);
        other.tick();
        other.addExternalRequest(new ExternalRequest(6, Direction.DOWN));
        List<Integer> ordered = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            TickResult result = other.tick();
            if (result.stoppedForRequest()) {
                ordered.add(result.floor());
                if (result.floor() == 9) {
                    other.addInternalRequest(10); // Before doors close / direction changes.
                    break;
                }
            }
        }
        ordered.addAll(drainAndCollectFloors(other, 40));
        eq(List.of(9, 10, 6), ordered,
                "New UP stop requested at 9 should be served before reversing to floor 6");
    }

    private static void testOppositeDirectionPickupIsNotMadeOnWrongSweep() {
        ElevatorHandler handler = handlerAt(9);
        handler.addInternalRequest(2);
        handler.tick(); // DOWN to 8.
        handler.addExternalRequest(new ExternalRequest(6, Direction.UP));
        eq(List.of(2, 6), drainAndCollectFloors(handler, 40),
                "UP hall call on floor 6 should be collected after reaching floor 2");
    }


    private static void testOppositeHallCallRemainsPendingWhenInternalStopOpensDoors() {
        ElevatorHandler handler = handlerAt(3);
        handler.addInternalRequest(9);
        handler.tick(); // Moving UP at floor 4.
        handler.addInternalRequest(6);
        handler.addExternalRequest(new ExternalRequest(6, Direction.DOWN));
        List<TickResult> events = drainAndCollectEvents(handler, 40);
        eq(List.of(6, 9, 6), floorSequence(events),
                "Internal passenger can leave at 6, DOWN hall pickup waits for return");
        eq(StopType.INTERNAL_DESTINATION, events.get(0).servedStops().get(0).type(),
                "First stop at 6 is only for internal destination");
        eq(Direction.DOWN, events.get(2).servedStops().get(0).requestedDirection(),
                "Second stop at 6 is for DOWN hall call");
    }

    private static void testCurrentFloorRequestBeforeReversal() {
        ElevatorHandler handler = new ElevatorHandler(new Elevator(1, 8, 0, 10));
        handler.addInternalRequest(9);
        TickResult arrival = handler.tick();
        eq(9, arrival.floor(), "Reached turnaround floor 9");
        handler.addInternalRequest(2); // DOWN request already queued.
        handler.tick(); // Close doors.
        handler.addExternalRequest(new ExternalRequest(9, Direction.UP));
        TickResult pickup = handler.tick();
        eq(9, pickup.floor(), "Pickup at current floor before reversing");
        isTrue(pickup.stoppedForRequest(), "New UP passenger should be picked up immediately");
        eq(Direction.UP, pickup.direction(), "Should not reverse before serving UP call at 9");
    }

    private static void testInvalidFloorAndDuplicateRequests() {
        ElevatorHandler handler = handlerAt(3);
        handler.addInternalRequest(5);
        handler.addInternalRequest(5);
        handler.addExternalRequest(new ExternalRequest(7, Direction.DOWN));
        handler.addExternalRequest(new ExternalRequest(7, Direction.DOWN));
        eq(2, handler.pendingCount(), "Duplicate stops should be deduplicated");
        expectThrows(() -> handler.addInternalRequest(10), "Out-of-range cabin button");
        expectThrows(() -> handler.addExternalRequest(new ExternalRequest(9, Direction.UP)),
                "No UP hall button on top floor");
        expectThrows(() -> handler.addExternalRequest(new ExternalRequest(0, Direction.DOWN)),
                "No DOWN hall button on bottom floor");
    }

    private static ElevatorHandler handlerAt(int floor) {
        return new ElevatorHandler(new Elevator(1, floor, 0, 9));
    }

    private static List<TickResult> drainAndCollectEvents(ElevatorHandler handler, int limit) {
        List<TickResult> events = new ArrayList<>();
        for (int i = 0; i < limit &&
                (handler.pendingCount() != 0 || handler.getElevator().getDoorState() == DoorState.OPEN); i++) {
            TickResult tick = handler.tick();
            if (tick.stoppedForRequest()) events.add(tick);
        }
        eq(0, handler.pendingCount(), "Scheduler must eventually serve all pending stops");
        return events;
    }

    private static List<Integer> drainAndCollectFloors(ElevatorHandler handler, int limit) {
        return floorSequence(drainAndCollectEvents(handler, limit));
    }

    private static List<Integer> floorSequence(List<TickResult> events) {
        return events.stream().map(TickResult::floor).toList();
    }

    private static void eq(Object expected, Object actual, String message) {
        assertions++;
        if (!expected.equals(actual)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void isTrue(boolean expression, String message) {
        assertions++;
        if (!expression) throw new AssertionError(message);
    }

    private static void expectThrows(Runnable action, String message) {
        assertions++;
        try {
            action.run();
            throw new AssertionError(message + ": expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Passed.
        }
    }
}
