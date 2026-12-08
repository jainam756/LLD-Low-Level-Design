# 10 GoF design patterns for Java LLD interviews

Use this shortlist to answer a design question in terms of concrete responsibilities. Start with the requirement that changed, identify the class that owns the affected data, and ask which behavior needs to vary. Each example is a small, runnable program.

## 1. Recognize the requirement

| Requirement you hear | Pattern | Interview problem to try |
| --- | --- | --- |
| Switch between algorithms for the same job | Strategy | Parking Lot fees, Rate Limiter algorithms, Tic-Tac-Toe win rules |
| The same operation behaves differently as an object moves through its lifecycle | State | Vending Machine, ATM |
| A base workflow needs subclasses to decide which product to create | Factory Method | Document export or notification delivery jobs |
| Construct a product in steps, possibly producing different representations from the same steps | Builder | HTTP Request, Meal Ordering, Report Builder |
| Two components must work together and their interfaces differ | Adapter | BookMyShow payment provider integration |
| Several independently registered subscribers react to an event | Observer | Stock Alerts, Auction System, order updates |
| Represent an action as an object so it can be queued or undone | Command | Text Editor undo, remote control |
| Combine optional behaviors around the same interface | Decorator | Coffee Shop add-ons, notification logging or metrics |
| Give a caller one simple operation that coordinates several components | Facade | Home Theatre, an entry point for online checkout |
| Let an ordered set of handlers decide whether to forward or finish a request | Chain of Responsibility | API Gateway checks, tiered support ticket routing |

## 2. Read and run the examples

### Strategy — delegate a decision

[Java example](src/main/java/patterns/StrategyExample.java) · [Parking Lot](../02-parking-lot/README.md) · [Rate Limiter](../06-rate-limiter/README.md)

`ParkingCheckout` holds a `FeePolicy`. Hourly and flat-rate policies both calculate the same kind of result. Checkout delegates the calculation to whichever policy it receives. Look for an explicit requirement to swap algorithms while keeping the surrounding workflow.

### State — delegate behavior by lifecycle stage

[Java example](src/main/java/patterns/StateExample.java) · [Vending Machine](../04-vending-machine/README.md)

`Machine` holds its current `State` and delegates coin insertion and dispensing to it. `Idle` and `Paid` decide what those operations do and when to transition. In BookMyShow, a seat enum and a few rules in `Show` cover the current transitions. State classes become useful when several operations have distinct behavior in each state.

### Factory Method — let a subclass create the product

[Java example](src/main/java/patterns/FactoryMethodExample.java) · [Snake and Ladder](../03-snake-and-ladder/README.md)

`ReceiptExporter` owns the validation and export workflow. `TextExporter` and `CsvExporter` override `createFormatter()` to choose the formatter their inherited workflow uses. Use this when subclasses own product selection inside a shared workflow. Snake and Ladder's `CellFactory` illustrates Simple Factory, where a single object centralizes the choice.

### Builder — assemble the product step by step

[Java example](src/main/java/patterns/BuilderExample.java)

`prepareJsonRequest` sets the timeout and header through a builder contract. One builder produces an immutable request, and the other produces a preview. A fluent builder for a single product is also common in Java when required inputs and optional settings would make a constructor hard to read.

### Adapter — translate at an integration boundary

[Java example](src/main/java/patterns/AdapterExample.java) · [BookMyShow](../07-bookmyshow/README.md)

`VendorPaymentAdapter` implements the application's `PaymentGateway` and holds the vendor client. It translates the operation and converts paise to decimal rupees. In BookMyShow, an adapter could let `BookingService` call its own refund interface while a provider SDK handles the external API.

### Observer — publish to subscribers

[Java example](src/main/java/patterns/ObserverExample.java)

`Inventory` owns the listener list and publishes a `StockAvailable` event when stock goes from zero to positive. The waitlist and storefront react independently. In a booking system, the same event could feed multiple interested components when those subscribers have independent reasons to react. BookMyShow currently calls one notification service directly.

### Command — give an action an object identity

[Java example](src/main/java/patterns/CommandExample.java)

`AppendText` holds the document and text to append. `Editor` executes commands and keeps successful actions in a history stack so it can undo the latest one. For Tic-Tac-Toe, a move record can hold the data. A Command becomes useful if execution and undo should travel together with the action.

### Decorator — layer optional behavior

[Java example](src/main/java/patterns/DecoratorExample.java)

`WithMilk` and `WithCaramel` both implement `Coffee` and wrap a `Coffee`. Each delegates to its wrapped object and adds its own price and description. The caller can stack new combinations through composition.

### Facade — make a subsystem easier to call

[Java example](src/main/java/patterns/FacadeExample.java)

`HomeTheatre` holds a projector, sound system and player. Its `watchMovie` method handles the startup sequence for the caller. For a checkout question, consider a facade when callers need one convenient operation across several existing components.

### Chain of Responsibility — route through ordered handlers

[Java example](src/main/java/patterns/ChainOfResponsibilityExample.java)

Each handler owns one check and holds the next handler. The sign-in check can reject immediately. A signed-in request passes to seat validation, which can forward to the checkout handler. A gateway with authentication, quotas and validation gives this pattern a concrete use.

### Quick distinctions

| If both patterns come to mind | Ask |
| --- | --- |
| Strategy or State | Is the variation a replaceable policy, or does the object's lifecycle determine current behavior? |
| Factory Method or Builder | Is the problem choosing a concrete product inside a workflow, or assembling a product in steps? |
| Adapter, Decorator or Facade | Do I need to translate an interface, wrap the same interface with behavior, or simplify access to several components? |
| Observer or Chain of Responsibility | Should independent subscribers react to the same event, or should each handler decide whether a request goes further? |
| Command or Strategy | Does the object represent one action with its inputs, or a reusable algorithm for an ongoing responsibility? |

## 3. Practice class ownership before choosing a pattern

Redo one problem at a time from a blank file. Use the existing solutions after your first implementation so the class relationships come from your own reasoning.

1. Read the requirements and write one invariant. For BookMyShow, one seat can have at most one confirmed booking per show.
2. Give every candidate class one responsibility. For each mutable field, write who owns it and which method may update it.
3. Draw the dependencies as sentences. `Screen` owns its physical seat layout. `Show` owns its show-specific seat entries. `BookingService` finds the show and coordinates checkout.
4. Trace one successful case and one failure using actual values. If a rule checks and updates several objects together, write where that operation must happen.
5. Implement the smallest working flow. Then add one change and see whether it points to a pattern. Compare your design with the repo's solution and explain one difference you would keep.

If you go blank in an interview, start with **what changes, who owns it, and what must always be true**. In BookMyShow, the physical `A7` stays the same across screenings. Its availability changes per show. That gives you `Seat`, `ShowSeat` and the owner of the booking rule before you choose any pattern.

### A rebuild order

| Problem | First flow to implement | Change or failure to try next |
| --- | --- | --- |
| Tic-Tac-Toe | Place a move and detect a win | Reject an occupied cell without advancing the turn |
| Parking Lot | Allocate a spot and issue a ticket | Change the fee policy without rewriting checkout |
| Snake and Ladder | Roll, resolve a jump, and advance the turn | Reject a cycle in the board configuration |
| Vending Machine | Insert payment and dispense | Try dispensing before payment or paying twice |
| Elevator | Route a hall request and move to a stop | Change the elevator selection rule |
| Rate Limiter | Admit up to N requests in a fixed window | Send concurrent requests for one user |
| BookMyShow | Hold a group of seats and confirm it | Handle expiry, then receive the same payment callback twice |

## 4. Run

From this directory with JDK 17 or newer:

```sh
javac --release 17 -d out src/main/java/patterns/*.java
java -cp out patterns.StrategyExample
```

Run another example by replacing `StrategyExample` with its class name, such as `AdapterExample` or `ChainOfResponsibilityExample`. Each example has its own `main` and uses only the JDK.
