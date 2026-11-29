package com.example.elevator;

import java.util.List;

/** Strategy Pattern: select which elevator will own an external hall request. */
public interface ElevatorSelectionStrategy {
    ElevatorHandler selectElevator(List<ElevatorHandler> handlers, ExternalRequest request);
}
