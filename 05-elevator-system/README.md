# Elevator System — Low-Level Design (Java)

An interview-sized elevator system for a **10-floor building (floors 0–9)** with **3 elevators**. This is the Java implementation of the design we discussed: the manager assigns hall requests, each elevator has its own handler and two directional priority queues, and movement is simulated **one floor per tick** so requests can arrive mid-journey.

> **Scope:** single-threaded simulation (Java 17+). Not hardware software, not an optimal traffic-control algorithm. The code includes a strategy that *prefers direction-compatible elevators*; a production scheduler would model predicted pickup time, load, safety, and fairness.

## Getting started

No libraries, build system, or downloads needed other than **JDK 17+**. Run these commands from the project root.

**macOS / Linux / Git Bash**

```bash
mkdir -p out
javac -d out $(find src/main/java src/test/java -name '*.java')
java -cp out com.example.elevator.Demo
java -cp out com.example.elevator.ElevatorSystemTest
```

**Windows PowerShell**

```powershell
New-Item -ItemType Directory -Force out | Out-Null
$files = Get-ChildItem -Recurse -Filter *.java -Path src/main/java,src/test/java | ForEach-Object FullName
javac -d out $files
java -cp out com.example.elevator.Demo
java -cp out com.example.elevator.ElevatorSystemTest
```

The test runner is dependency-free and prints `All tests passed (...)` when successful.

## Responsibilities / classes

| Class | Responsibilities |
|---|---|
| `Elevator` | Owns elevator ID, current floor, direction, door state; can `moveOneFloor()`, `openDoors()`, `closeDoors()` |
| `ElevatorHandler` | Owns two priority queues, schedules internal destinations and direction-specific external pickups, determines direction, handles one simulation tick |
| `ElevatorManager` | Holds all elevator handlers; routes hall requests via selection strategy and cabin requests by elevator ID; advances all elevators |
| `ElevatorSelectionStrategy` | Interface to replace the assignment algorithm without changing the manager |
| `DirectionAwareSelectionStrategy` | Simple direction-first heuristic with distance/workload tie-breaks |
| `ExternalRequest` | Hall call: `(sourceFloor, requestedDirection)`; destination isn't known yet |
| `Stop` | `(floor, type, requestedDirection)`; distinguishes cabin destinations from hall pickups |
| `Direction`, `DoorState`, `StopType` | Enums for state and type |
| `TickResult` | Snapshot after each tick (including pickups or cabin stops served) |

`Floor` is deliberately **not** a class: the current requirements only need a floor number and validation. A separate class is warranted when adding floor panels, displays, sensors or per-floor hardware.

## Class diagram

```mermaid
classDiagram
    class ElevatorManager {
        -List~ElevatorHandler~ handlers
        -ElevatorSelectionStrategy strategy
        +requestElevator(ExternalRequest) int
        +selectDestination(id, floor)
        +tickAll() List~TickResult~
    }
    class ElevatorSelectionStrategy {
        <<interface>>
        +selectElevator(handlers, request) ElevatorHandler
    }
    class DirectionAwareSelectionStrategy {
        +selectElevator(handlers, request) ElevatorHandler
    }
    class ElevatorHandler {
        -Elevator elevator
        -PriorityQueue~Stop~ upStops
        -PriorityQueue~Stop~ downStops
        +addInternalRequest(floor)
        +addExternalRequest(ExternalRequest)
        +tick() TickResult
    }
    class Elevator {
        -int id
        -int currentFloor
        -Direction direction
        -DoorState doorState
        +getCurrentFloor() int
        ~moveOneFloor()
        ~openDoors()
        ~closeDoors()
    }
    class ExternalRequest {
        +int sourceFloor
        +Direction requestedDirection
    }
    class Stop {
        +int floor
        +StopType type
        +Direction requestedDirection
    }
    ElevatorManager "1" o-- "many" ElevatorHandler
    ElevatorManager --> ElevatorSelectionStrategy
    ElevatorSelectionStrategy <|.. DirectionAwareSelectionStrategy
    ElevatorHandler "1" *-- "1" Elevator
    ElevatorHandler --> Stop
    ElevatorManager ..> ExternalRequest
    ElevatorHandler ..> ExternalRequest
```

## End-to-end flow

### External hall call

```mermaid
sequenceDiagram
    actor Passenger
    participant M as ElevatorManager
    participant S as ElevatorSelectionStrategy
    participant H as ElevatorHandler
    participant E as Elevator
    Passenger->>M: requestElevator(floor=4, UP)
    M->>S: selectElevator(handlers, request)
    S-->>M: Elevator E1's handler
    M->>H: addExternalRequest(4, UP)
    loop On each simulation tick
        M->>H: tick()
        H->>E: setDirection() / moveOneFloor()
        H->>H: Check stops + hall direction
    end
    H->>E: openDoors() at pickup floor
    Note over Passenger,E: Passenger boards; destination may be entered while doors are open
    Passenger->>M: selectDestination(E1, 8)
    M->>H: addInternalRequest(8)
    M->>H: tick()
    H->>E: closeDoors()
    Note over H,E: Continue until floor 8, then open doors
```

### Internal destination

`Passenger inside E1 -> ElevatorManager.selectDestination(E1, 5) -> E1.ElevatorHandler.addInternalRequest(5) -> relevant queue -> tick() -> Elevator.moveOneFloor() -> openDoors() at 5`.

The manager **routes**, but does **not select another elevator** for cabin requests. The handler may also be called directly by a simulated cabin panel; the manager API is convenient for a public entry point.

### Door handling

When a stop is served, doors open. **The following tick closes the doors**, allowing requests to be added between ticks (including before the direction decision at a turnaround). Cabin requests are independent events; they can also arrive while the car is moving.

## How the two heaps work

- `upStops`: **min-heap** by floor, prioritizing increasing floors.
- `downStops`: **max-heap** by floor, prioritizing decreasing floors.
- A `Stop` retains hall-call direction and stop type; queues aren't just raw integer floor values.
- An opposite-direction hall call is normally serviced **on the return sweep**, not on the first pass. At the end of a sweep, the elevator may stop at the turnaround floor and pick up a passenger requesting the reverse direction.
- If no suitable stop is in front of the elevator, the handler can **reposition** toward a deferred hall call rather than get stuck.
- Two heaps indicate scheduling preference; a stop's requested direction still determines whether pickup is eligible. We use a tiny pending set to deduplicate and inspect direction metadata.

**Example A — queued intermediate destination**

```text
E1 floor 2, UP: [8]
Passenger inside selects 5 -> UP: [5, 8]
Stop order: 5 -> 8
```

**Example B — DOWN hall pickup while travelling UP**

```text
E1 floor 3, moving UP, destinations 5 and 9
New external request: floor 6, DOWN
Stop order: 5 -> 9 -> 6
(Do not pick up the DOWN passenger when first passing floor 6.)
```

**Example C — idle car travels UP for a DOWN request**

```text
E1 IDLE at 5; passenger at 8 presses DOWN
Travel: 5 -> 6 -> 7 -> 8 (pickup)
Passenger selects 2 while doors open
Travel: 8 -> 7 -> ... -> 2
```

**Example D — new request at turnaround**

```text
Using floors 0..10 for this edge case:
E1 UP to 9; DOWN pickup at 6 awaits return
At 9, doors open and a passenger selects 10
Serve 10 first, then reverse to pick up at 6
```

## Design decisions / trade-offs

1. **Strategy Pattern** is used only for *which elevator to assign*. `ElevatorHandler` owns the independent decision of *which floor to visit next*.
2. **No Door class:** door state and operations are small enough to remain in `Elevator`. Introduce a `Door` component if we model obstruction sensors or door faults.
3. **One-floor ticks:** unlike jumping from 2 directly to 8, ticks allow dynamic requests to arrive between floors. No blocking movement loop.
4. **No redundant ElevatorController:** handler coordinates scheduling and movement; elevator stores and mutates physical state. Split them later if hardware commands, events, and safety become substantial.
5. **Stop metadata matters:** external hall request `(6, DOWN)` differs from an internal destination `6`. Storing only integers would pick up the wrong-direction hall passenger.
6. **Deduplication:** a `Set<Stop>` avoids identical concurrent hall/cabin presses multiplying stops. Requests in different directions on the same floor remain distinct.
7. **Efficiency vs clarity:** Java heaps order floors, but scheduling occasionally scans pending stops and removes a served stop from a heap in `O(n)`. With only ten floors, clarity is preferable. A production version could use indexed `TreeSet`s plus keyed request maps.
8. **Fairness:** repeated same-direction requests can delay the other direction (starvation). Mitigations include aging, waiting-time limits, better ETA scoring, batching and load balancing.
9. **Concurrency & safety out of scope:** simulation can *interleave* multiple requests, but is not thread-safe for truly concurrent Java callers. Real elevator hardware requires synchronization, load limits, door interlocks, motion sensing, emergency handling, and fault recovery.
10. **Boarding and destination selection:** doors stay open for one conceptual tick; actual boarding timers/door-obstruction events are not modelled.

## Complexity (informal)

- Add a stop: internal requests use heap insertion `O(log S)` and set membership `O(1)` expected; external requests may first scan a heap, giving `O(S)` worst-case.
- Tick: `O(S)` pending-stop scans, and removing a served stop from heap may take `O(S)`; `S` is a small number of scheduled stops.
- Choose an elevator: `O(E)` across `E` elevators.
- Memory: `O(S + E)` across request storage and elevator objects (aggregate over elevators).

## Interview revision notes

- **Key entities:** `Elevator`, `ElevatorHandler`, `ElevatorManager`, `ExternalRequest`, `Stop`, `ElevatorSelectionStrategy`.
- **Two types of request:** hall call has a *pickup floor + desired direction*; cabin call has a *destination floor*.
- **Important distinction:** assignment strategy chooses **which elevator**, handler chooses **which stop next**.
- **Scheduling:** one ascending heap and one descending heap; reverse when current-direction obligations end, re-evaluating after the door-open window.
- **Open vs closed doors:** movement only occurs with doors closed.
- **Best interview trade-off:** keep the first version simple; mention fairness, load, concurrency, door sensors and emergency handling only when asked.
- **Common follow-up:** Why move one floor at a time? To simulate receiving fresh requests while en route.
- **Common follow-up:** Why not use FIFO? If travelling 2->8 and a new stop 5 arrives, FIFO might incorrectly go to 8 before 5.
- **Common follow-up:** How do you prevent wrong-direction pickups? Carry hall direction in the stop metadata, not just the floor.

## Files

```text
Elevator-System-LLD/
├── README.md
├── .gitignore
└── src/
    ├── main/java/com/example/elevator/
    │   ├── Demo.java
    │   ├── Elevator.java
    │   ├── ElevatorHandler.java
    │   ├── ElevatorManager.java
    │   ├── ElevatorSelectionStrategy.java
    │   ├── DirectionAwareSelectionStrategy.java
    │   ├── ExternalRequest.java
    │   ├── Stop.java
    │   ├── StopType.java
    │   ├── Direction.java
    │   ├── DoorState.java
    │   └── TickResult.java
    └── test/java/com/example/elevator/
        └── ElevatorSystemTest.java
```

Add this folder to your `LLD-Low-Level-Design` GitHub repo and push it when ready.
