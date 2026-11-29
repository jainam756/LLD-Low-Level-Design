package com.example.elevator;

import java.util.List;

/** Run with: java -cp out com.example.elevator.Demo */
public final class Demo {
    private Demo() {}

    public static void main(String[] args) {
        ElevatorManager manager = new ElevatorManager(List.of(
                new Elevator(1, 2, 0, 9),
                new Elevator(2, 6, 0, 9),
                new Elevator(3, 9, 0, 9)),
                new DirectionAwareSelectionStrategy());

        // E1 goes UP to 8. A hall call on floor 4 (UP) is direction-compatible.
        manager.selectDestination(1, 8);
        manager.tickAll(); // E1 moves from floor 2 to floor 3.
        int assigned = manager.requestElevator(new ExternalRequest(4, Direction.UP));
        System.out.println("Floor 4 UP assigned to E" + assigned);

        // A DOWN pickup at floor 6 is deferred until E1 returns from 8.
        manager.getHandler(1).addExternalRequest(new ExternalRequest(6, Direction.DOWN));
        manager.selectDestination(1, 5); // Cabin selection while moving.

        for (int tick = 1; tick <= 20; tick++) {
            for (TickResult result : manager.tickAll()) {
                if (result.elevatorId() == 1) {
                    if (result.stoppedForRequest()) {
                        System.out.printf("tick %2d: E1 STOP at %d, served %s%n",
                                tick, result.floor(), result.servedStops());
                    } else {
                        System.out.printf("tick %2d: E1 floor %d, %s, doors %s%n",
                                tick, result.floor(), result.direction(), result.doorState());
                    }
                }
            }
        }
    }
}
