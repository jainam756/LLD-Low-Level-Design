package com.example.elevator;

/** A hall-button request: the destination floor is not known yet. */
public record ExternalRequest(int sourceFloor, Direction requestedDirection) {
    public ExternalRequest {
        if (requestedDirection == null || requestedDirection == Direction.IDLE) {
            throw new IllegalArgumentException("A hall request must specify UP or DOWN");
        }
    }
}
