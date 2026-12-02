# 07. BookMyShow — Low-Level Design (Java)

A Java 17, single-JVM movie ticket booking exercise. The central rule is that each seat can be booked only once per show, and a checkout holds or books its entire seat selection together.

## 1. Requirements and scope

The customer journey is **choose a city → browse movies and showtimes → choose seats → pay → receive confirmation**. The runnable exercise seeds the catalogue in `Main` and implements seat availability, group holds, and payment confirmation. City and movie browsing are part of the domain model. The demo starts with a known show ID.

- The same screen can host multiple shows. Each show has independent availability.
- An available set of seats can be held for one customer for a limited time.
- Expired holds release their seats for another checkout. A late captured payment needs a refund.
- Repeated payment callbacks must reuse the original booking or refund outcome.
- Payment and notification integrations are simulated. The demo uses a five-minute hold and a controllable clock.

## 2. Core entities and responsibilities

| Type | Responsibility |
| --- | --- |
| `Movie` | Shared movie identity and title |
| `Theatre` | Theatre name, city and list of screens |
| `Screen` | Physical seating layout |
| `Seat` | Physical seat ID, row and number |
| `Show` | Movie, screen and start time. Owns seat inventory, holds, the payment outcome map and the lock guarding them |
| `ShowSeat` | Private entry in a show's inventory. References a physical seat and stores its status and current hold ID |
| `SeatHold` | One checkout attempt with a hold ID, user ID, exact seat IDs and expiry |
| `CapturedPayment` | Trusted input carrying the payment ID and its original show, user and hold IDs |
| `BookingOutcome` | A confirmed booking or a pending/completed refund |
| `BookingService` | Finds the shared `Show` instance and coordinates confirmation, refunds and notifications |

## 3. UML class diagram

`Movie`, `Theatre`, `Screen` and `Seat` are records nested in `Cinema`. The diagram shows the domain relationships and the main booking dependencies.

```mermaid
classDiagram
    class Show {
        -Object seatLock
        -Map seatsById
        -Map holdsById
        -Map outcomesByPaymentId
        +seatAvailability()
        ~holdSeats(userId, seatIds, duration)
        ~confirmBooking(paymentId, userId, holdId)
    }

    class ShowSeat {
        -SeatStatus status
        -UUID currentHoldId
    }

    class SeatHold {
        +UUID id
        +String userId
        +List seatIds
        +Instant expiresAt
    }

    class BookingService {
        +holdSeats(showId, userId, seatIds)
        +confirmBooking(payment)
    }

    class BookingOutcome {
        <<interface>>
    }

    class PaymentGateway {
        <<interface>>
        +refundPayment(paymentId, idempotencyKey)
    }

    class NotificationService {
        <<interface>>
        +bookingConfirmed(booking)
    }

    Theatre "1" --> "*" Screen : contains
    Screen "1" --> "*" Seat : defines layout
    Show "*" --> "1" Movie : screens
    Show "*" --> "1" Screen : uses
    Show "1" *-- "*" ShowSeat : owns
    ShowSeat "*" --> "1" Seat : references
    Show "1" --> "*" SeatHold : stores
    ShowSeat ..> SeatHold : currentHoldId
    Show --> BookingOutcome : records by paymentId
    BookingOutcome <|.. Confirmed
    BookingOutcome <|.. Refund
    BookingService --> Show : resolves by showId
    BookingService ..> CapturedPayment : handles
    BookingService --> PaymentGateway
    BookingService --> NotificationService
```

## 4. Booking flow

### Reserve the whole group

`BookingService.holdSeats(showId, userId, seatIds)` resolves the show and passes it the selection. Under the show's lock, `Show` reads the time and checks every selected seat before changing any of them. If every seat is available, it creates one hold and sets each seat to `HELD` with the same `currentHoldId`.

If User 1 already holds `A8` and User 2 requests `[A7, A8]`, User 2's request fails and `A7` stays available. An empty selection, duplicate IDs or unknown seat IDs are rejected.

```mermaid
stateDiagram-v2
    [*] --> AVAILABLE
    AVAILABLE --> HELD : Entire selection is available
    HELD --> AVAILABLE : Hold expires, effective availability
    HELD --> BOOKED : Captured payment and matching active hold
```

Expiry is evaluated when availability is read or a new hold is attempted. An expired entry can still store `HELD` internally. Its effective status is `AVAILABLE`, so the next successful hold replaces the old hold ID. A hold is active only while `now < expiresAt`.

### Handle a captured payment

The payment provider's callback is an inbound event that can be retried. The booking notification is a separate outbound message for the customer.

```mermaid
sequenceDiagram
    participant P as Payment integration
    participant B as BookingService
    participant S as Show
    participant G as PaymentGateway
    participant N as NotificationService

    P->>B: confirmBooking(CapturedPayment)
    B->>S: confirmBooking(paymentId, userId, holdId)
    Note over S: Under seatLock, check saved outcome first
    alt Existing outcome
        S-->>B: Saved booking or refund outcome
    else First delivery and hold matches
        Note over S: Mark all held seats BOOKED and save booking
        S-->>B: Confirmed, booking created
    else First delivery and hold has expired or is invalid
        Note over S: Save refund PENDING
        S-->>B: Refund pending
    end
    Note over B,S: Show has released seatLock
    alt Booking just created
        B->>N: bookingConfirmed(booking)
    else Refund pending
        B->>G: refundPayment(paymentId, stable key)
        G-->>B: Refund completed
        B->>S: completeRefund(paymentId)
    end
    B-->>P: Booking or refund outcome
```

A new confirmation checks that the hold belongs to the user, its expiry is in the future, and every seat in that hold is still linked to its ID. The group is booked in one operation. If User 1's hold `H1` expires and User 2 takes those seats under `H2`, User 1's late payment is refunded. The seats stay held under `H2`.

## 5. Design decisions from the discussion

| Question | Decision and reasoning |
| --- | --- |
| Where does the booking flag live? | Put it on the show-specific seat entry. The physical `A7` belongs to the screen, so the 3 PM and 7 PM shows share its layout data while tracking availability independently. |
| How do theatres and movies relate? | `Show` connects one movie to one screen at one time. A theatre's screens and their scheduled shows determine its movie listings. The same movie can appear in shows at several theatres. The movie record has one reason to change: its own metadata. |
| Do we need `AbstractMovie`? | A concrete movie record works because the variation we identified was where and when the movie plays. Each screening is a separate `Show`. |
| Is `BookingService` tightly coupled to `Show`? | The dependency is one-way. The service coordinates checkout and external calls. The show owns the inventory and enforces its rules. Ordinary domain references from `Show` to `Movie` and `Screen` express real relationships. |
| What does a seat's status need to express? | `AVAILABLE`, `HELD`, and `BOOKED` cover browsing, checkout and confirmed tickets. A boolean can represent instant booking. Checkout adds the temporary state. |
| Why add `SeatHold`? | User and expiry fields per seat are enough for individual holds. A group record remembers that `A7` and `A8` were selected together. It stores ownership and expiry once and identifies separate checkout attempts by the same user. |
| Why confirm by hold ID? | The hold supplies the authoritative seat list. Accepting a fresh list would let a caller submit only `A7` from an `[A7, A8]` checkout unless the server also remembered and checked the original group. |

## 6. Concurrency and idempotency

### What acquiring the show's lock means

Each `Show` has a private `Object seatLock`. Entering `synchronized (seatLock)` acquires that object's Java monitor. Another thread trying to enter a block protected by the same monitor waits until the first exits. Every availability read and seat update for a show uses that same monitor and the same `Show` instance.

This is the rate-limiter read–check–update pattern at a different scope. The rate limiter locks one user's state. Here a single request can touch several seats, so the show locks the full check-and-update across the group. Different shows use different lock objects. The lock is released after updating memory, and the customer's hold can remain valid for minutes. The hold ID identifies that reservation.

### Why check the payment ID first?

A provider might retry after timing out even though the original call succeeded. `outcomesByPaymentId` records the booking decision for a captured payment. For example, `P123 → Confirmed(B42)` means payment `P123` already produced booking `B42`.

Look up and record this result under the same lock that changes the seats. If a duplicate arrives after the first confirmation, it sees `B42` even if the original hold has since expired. Validating the hold first could incorrectly send an already-booked payment down the refund path. For a successful booking, only the callback that creates it invokes the notification.

### What an idempotency key does

An idempotency key identifies an operation across retries. The booking service uses `paymentId` to deduplicate confirmation. Refund requests use a stable key such as `full-refund-P123` so the provider can recognize retries of that refund.

If a refund call times out, the in-memory outcome stays `PENDING`. A later delivery can retry with the same refund key. Concurrent deliveries that both observe `PENDING` can call the gateway, so the gateway must honor that key to prevent two refunds. After the gateway returns successfully, the show records `COMPLETED`.

## 7. Patterns and principles

- **Service Layer** keeps checkout orchestration in `BookingService`.
- **Encapsulation and single responsibility** give `Show` control of seat invariants and keep catalogue data in the cinema records.
- **Dependency injection** supplies the clock, payment gateway and notification service, which lets the demo use controlled time and simulated integrations.
- **Seat state machine** uses an enum and transitions in `Show`. The GoF **State** pattern delegates state-dependent behavior to state classes, as in Vending Machine. This exercise uses three enum values and a small set of transition rules.
- **GoF recap**. Strategy recurs in earlier exercises through winning, parking, dice, elevator assignment and rate-limiting policies. Snake and Ladder uses a Simple Factory for cell creation. GoF Factory Method delegates creation to subclasses, and Builder handles staged construction. Neither is used in this flow. A pricing Strategy would make sense if interchangeable pricing policies became a requirement.

## 8. Trade-offs and extension points

| Operation | Expected local cost |
| --- | --- |
| Build seat inventory for a show with S seats | O(S) time and space |
| Read seat availability | O(S) time and snapshot space |
| Hold or confirm K selected seats on a first attempt | O(K) time |
| Look up a saved payment outcome | O(1) time |

Each show retains its hold history and payment outcomes for the life of the process. Locking is JVM-local. A deployment across instances would need shared durable data and an atomic update for the seats and payment outcome. A Redis lookup followed by a separate write leaves a race between workers. The same operation would need a transaction or atomic script.

The payment integration is trusted to verify the captured payment and resolve the original show, user and hold IDs. Refund retries rely on provider idempotency. Notifications are best effort in the demo. Durable delivery would require persisting a notification event with the booking and retrying delivery separately.

## 9. Run and verify

From this directory with JDK 17 or newer:

```sh
javac --release 17 -d out src/main/java/bookmyshow/*.java
java -cp out bookmyshow.Main
```

The dependency-free demo throws an error if a check fails. It uses a manually advanced clock to verify expiry at the exact hold boundary and exercises a failed group hold, reassignment after expiry, a late payment and its duplicate, two concurrent callbacks for a successful payment, and seat isolation between shows.

## 10. Interview revision notes

**30-second summary.** “A screen defines the physical seats. A show tracks availability and owns a lock so it can hold a whole seat group atomically. A hold ID identifies one checkout and its expiry. When payment succeeds, I look up the payment ID before validating the hold. Then I book the group or record a refund under the same lock.”

- **How do you arrive at these entities?** Ask what stays the same and what changes. The layout stays the same across shows. Availability changes per show. Movie metadata stays the same across theatres. Scheduling changes per screening.
- **How much help will the interviewer give?** It varies. Think aloud about the model and use the 3 PM and 7 PM example to check that your ownership decision works.
- **Why check expiry even for the owner?** A later checkout might already have reserved the seats. Check both the time and the current hold ID before booking.
- **What if two users request overlapping seat groups?** The first successful update claims its group. The second request checks under the same lock and leaves its entire selection untouched if any seat is unavailable.
- **What if payment succeeds after expiry?** Save the refund decision and issue the refund outside the show lock. A newer checkout keeps its hold.
