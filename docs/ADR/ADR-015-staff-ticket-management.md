# ADR-015 Staff ticket management

- Status: Accepted
- Date: 2026-12-04

## Context

Staff need to see real bookings and resolve pending orders. Cinema managers are
assigned to one cinema by cinema-service. Booking and payment retain independent
state and ownership under ADR-006 and ADR-009.

## Decision

- Booking-service serves staff ticket lists. For a Cinema Manager, it checks the
  current assignment through the cinema-service manager API with the user's
  bearer token, then queries its own showtime snapshots and bookings by the
  returned cinema ID. The caller supplies no cinema scope. Use a bounded call
  before reading booking data and fail closed when assignment cannot be verified.
- Admins can read bookings across cinemas. The workspace reads the payment
  summary on demand from payment-service for Admin users. It exposes payment
  status and amount without checkout instructions or provider references.
- Only Admins can cancel a pending booking. Booking-service takes its existing
  reservation, booking and seat locks, releases seats still owned by that
  booking, and records cancellation and release events in its local outbox.
  Repeated cancellation is idempotent. When confirmed payment arrives late,
  the existing compensation path requests a refund. The staff actor and fixed
  reason code are retained with the cancellation event under existing outbox and
  Kafka retention.

## Consequences

Cinema-service availability is required for manager ticket reads. Customer
checkout and system-wide Admin booking reads do not depend on this lookup.
Payment data reaches the Admin workspace independently of the booking list, so
the UI can report a payment lookup failure separately. The booking operation
does not let staff set payment status, confirm a pending payment, or undo an
already confirmed ticket.
