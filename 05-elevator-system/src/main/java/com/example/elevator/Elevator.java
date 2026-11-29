package com.example.elevator;

/** Represents a physical elevator; it does not decide how requests are ordered. */
public final class Elevator {
    private final int id;
    private final int minFloor;
    private final int maxFloor;
    private int currentFloor;
    private Direction direction = Direction.IDLE;
    private DoorState doorState = DoorState.CLOSED;

    public Elevator(int id, int initialFloor, int minFloor, int maxFloor) {
        if (minFloor >= maxFloor || initialFloor < minFloor || initialFloor > maxFloor) {
            throw new IllegalArgumentException("Invalid floor range or initial floor");
        }
        this.id = id;
        this.currentFloor = initialFloor;
        this.minFloor = minFloor;
        this.maxFloor = maxFloor;
    }

    public int getId() { return id; }
    public int getCurrentFloor() { return currentFloor; }
    public int getMinFloor() { return minFloor; }
    public int getMaxFloor() { return maxFloor; }
    public Direction getDirection() { return direction; }
    public DoorState getDoorState() { return doorState; }

    /** Only the handler chooses the travel direction. */
    void setDirection(Direction direction) {
        if (direction == null) throw new IllegalArgumentException("Direction is required");
        this.direction = direction;
    }

    /** A simulation tick moves exactly one floor; doors must be closed. */
    void moveOneFloor() {
        if (doorState != DoorState.CLOSED) {
            throw new IllegalStateException("Cannot move with doors open");
        }
        int delta = switch (direction) {
            case UP -> 1;
            case DOWN -> -1;
            case IDLE -> 0;
        };
        if (delta == 0) return;
        int next = currentFloor + delta;
        if (next < minFloor || next > maxFloor) {
            throw new IllegalStateException("Movement would leave the building");
        }
        currentFloor = next;
    }

    void openDoors() {
        if (doorState == DoorState.OPEN) return;
        doorState = DoorState.OPEN;
    }

    void closeDoors() {
        doorState = DoorState.CLOSED;
    }
}
