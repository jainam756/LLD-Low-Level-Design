package com.example.elevator;

/** An internal destination or a pickup with its passenger's requested direction. */
public record Stop(int floor, StopType type, Direction requestedDirection) {
    public Stop {
        if (type == null) {
            throw new IllegalArgumentException("Stop type is required");
        }
        if (type == StopType.INTERNAL_DESTINATION && requestedDirection != null) {
            throw new IllegalArgumentException("Internal stops do not carry a hall direction");
        }
        if (type == StopType.EXTERNAL_PICKUP &&
                (requestedDirection == null || requestedDirection == Direction.IDLE)) {
            throw new IllegalArgumentException("External pickups must specify UP or DOWN");
        }
    }

    public static Stop internal(int floor) {
        return new Stop(floor, StopType.INTERNAL_DESTINATION, null);
    }

    public static Stop pickup(ExternalRequest request) {
        return new Stop(request.sourceFloor(), StopType.EXTERNAL_PICKUP,
                request.requestedDirection());
    }
}
