# Project Status

Current phase: Phase 2 — Core Domain Services and frontend prototype

Completed:
- Phase 0 — Architecture
- Phase 1 — Infrastructure

In progress:
- Phase 2 — Core Domain Services

Implemented in Phase 2:
- Shared Admin/Cinema Manager workspace under `/admin`: managers see the assigned cinema, its rooms/seats, schedules and ticket orders. Admin can manage accounts and assignments, read payment summaries and cancel pending ticket orders. Owner services enforce authorization. See `docs/admin-ui.md`.
- Optional stateless structured AI catalog queries with Java orchestration (ADR-011/014); focused fake-provider tests restored. No database, persistent history or booking/payment operations. Production authorization/request limits and live extraction-quality evaluation remain outstanding.
- Six service-owned PostgreSQL reference schemas at `src/main/resources/db/schema.sql`, including cinema-manager assignments, with matching JPA entities and repositories.
- Manual managed-database schema updates (ADR-013); Hibernate mapping validation remains enabled and automatic SQL initialization is disabled. Earlier PostgreSQL Testcontainers checks covered mappings and constraints; backend tests are currently paused.
- Database-level tests for seat row locking and unique sale, published showtime overlap, and payment webhook deduplication.
- A responsive React/TypeScript frontend prototype covering discovery, movie details, showtime and cinema selection, accessible seat selection, mock checkout/payment, confirmation, authentication screens, and booking history.
- Typed frontend contracts and a replaceable `UI -> TanStack Query hook -> service -> mock API` boundary. Mock state is persisted locally for demo purposes only.

Not yet implemented:
- AI seat-availability awareness, model tool calling, event-driven catalog projections, and production authorization/request limits for chat (port 8087).
- Business APIs and application services for authentication, catalog, scheduling, booking, payment, and notification.
- Kafka relays/consumers, reservation expiry processing, and end-to-end Saga workflows.
- Real frontend-to-backend integration and the full concurrency/idempotency test suite for those workflows.

Next:
- Phase 3 — Implement auth and read-only movie/cinema APIs, then replace the corresponding frontend mock services.
- Phase 4 — Booking Engine and real seat availability/reservation integration.
