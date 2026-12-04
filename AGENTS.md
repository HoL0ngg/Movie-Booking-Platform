# Cinema Booking Platform — Agent Instructions

## 1. Project Mission

Build and maintain a reliable cinema ticket booking platform using a microservices architecture.

The most important system properties, in priority order, are:

1. booking correctness
2. prevention of double booking
3. payment correctness
4. transactional consistency
5. idempotency
6. clear service boundaries
7. maintainability
8. security
9. observability
10. user experience

Correctness must never be sacrificed for performance or implementation convenience.

---

## 2. Technology Stack

**Frontend:** React, TypeScript, Vite, React Router, TanStack Query, Zustand (only for genuine global client state), Framer Motion, Three.js / React Three Fiber.

**Backend:** Java 21, Spring Boot 4.1.1, Spring Web, Spring Security, Spring Data JPA, Spring Validation, PostgreSQL (managed on Supabase), Redis, Kafka, OpenAPI / Swagger. `ai-service` uses Spring AI 2.0.1 with OpenRouter (OpenRouter OpenAI-compatible API), using model `openrouter/free`.

**Testing:** JUnit Jupiter, AssertJ, Spring Boot Test, Testcontainers PostgreSQL, Playwright. Install specialized test helpers only when concrete tests need them.

**Infrastructure:** Docker, Docker Compose, PostgreSQL, Redis, Kafka.

---

## 3. Development Commands

> These commands should reflect the actual repository (see current status in Section 4). Verify them against the current Maven wrappers, `pom.xml`, `package.json`, and Docker Compose files before changing them. Do not invent missing commands.

**Environment**
```bash
docker compose up -d
docker compose down
```

**Backend (installed Maven; no Maven wrapper exists)**
```bash
# From the repository root
mvn package
mvn -pl services/ai-service spring-boot:run
# From the relevant service directory
mvn spring-boot:run
mvn package
```

Backend test dependencies remain temporarily removed except in `cinema-service` (focused admin/PostgreSQL tests) and `ai-service` (structured queries, adapters and startup). The parent still sets `maven.test.skip=true`; run cinema tests with `mvn -pl services/cinema-service test -Dmaven.test.skip=false` (PostgreSQL tests require Docker). AI service now restores focused structured-query, adapter and startup tests with `spring-boot-starter-test`; run `mvn -pl services/ai-service test -Dmaven.test.skip=false` without live inference or Docker. `mvn test` without overrides currently runs no tests. To restore other modules, add `spring-boot-starter-test` and the Spring Boot/PostgreSQL/JUnit Testcontainers dependencies where needed, then remove the skip property or pass `-Dmaven.test.skip=false`. After restoration, use `mvn test` or `mvn test -Dtest=ClassName#methodName`.

**Database schema management**

Stateful services use externally provisioned schemas and Hibernate schema validation. Flyway has been removed (ADR-013); SQL initialization is disabled. Maintain each service's reference DDL at `src/main/resources/db/schema.sql` when updating its managed database manually. These files describe an empty database and must not be replayed on an existing database. `ai-service` is stateless and has no schema.

**Frontend (from `frontend/`)**
```bash
npm install
npm run dev
npm run build
npm run lint
npm run test
npm run test:e2e
```

Do not invent or guess a command that is not defined here or in the service's own `pom.xml` / `package.json` scripts.

---

## 4. System Architecture

Deployables: `frontend/`, `api-gateway` (module `gateway/`), `auth-service`, `movie-service`, `cinema-service`, `booking-service`, `payment-service`, `notification-service`, `ai-service`. The AI extension is recorded in `docs/ADR/ADR-011-optional-ai-service.md`.

Communication:
- REST for synchronous request/response
- Kafka for asynchronous domain events

Distributed workflows use the **Saga** and **Transactional Outbox** patterns.

Do not introduce additional microservices unless there is a clear business capability and bounded-context reason. See Section 16 for relevant implementation guidance.

### Current Status

Infrastructure and initial service skeletons created during Phase 1
already exist.

Treat existing working infrastructure as established repository state.
Inspect it before proposing replacement or regeneration.

Future phases build incrementally on the current repository.

Phase 2 includes service-owned schemas and a frontend prototype under `frontend/`. `ai-service` is stateless on port 8087 with health/info and trace IDs. A temporary unauthenticated `POST /api/v1/ai/chat` endpoint is available when `AI_CHAT_PROVIDER=openai` and `OPENROUTER_API_KEY` is supplied. It uses `openrouter/free` for structured query extraction and answer composition. Java validates filters, calls movie/cinema public APIs, and falls back to verified results when composition fails (ADR-014). Schedule queries cover at most eight days within 90 days; no prompt cache, database access or seat availability. Other routes remain denied; production authorization and request limits are still required. Default provider is `openai` and requires `OPENROUTER_API_KEY`; explicitly set `AI_CHAT_PROVIDER=none` to start without provider credentials. Core booking/payment flows remain independent of AI availability.

---

## 5. Service Ownership

Each microservice owns its own data. A service **must not**:
- query another service's database directly
- modify another service's tables
- create cross-service SQL joins
- depend on another service's persistence entities

Cross-service communication happens only through APIs or domain events.

---

## 6. Service Responsibilities

**auth-service** — Owns users, authentication, credentials, roles, tokens. Handles registration, login, authentication, authorization, user identity.

**movie-service** — Owns movies, genres, actors, directors, movie metadata. Handles catalog, details, search, filtering, now-showing/upcoming.

**cinema-service** — Owns cinemas, auditoriums, physical seat definitions, showtimes. Handles cinema/auditorium configuration, seat layouts, showtime scheduling. Physical seat definitions do **not** represent booking availability.

**booking-service** — Owns showtime seat inventory, reservations, bookings, booking items, seat holds. Is the authoritative owner of booking state and seat availability. PostgreSQL is the source of truth; Redis must never be the sole authority for seat reservation correctness.

**payment-service** — Owns payment attempts, provider transaction references, payment state, refund state, webhook processing. Payment provider integrations are isolated inside this service; `booking-service` must never integrate directly with an external payment provider.

**notification-service** — Handles booking confirmation, email notifications, payment notifications, optional ticket/QR delivery. Processing is asynchronous; notification failure must never roll back a successful booking.

**ai-service** — Owns optional cinema assistance, recommendation behavior, prompts, and model-provider integration. Initially stateless: no database, Kafka, vector store, or persisted conversations. Suggestions are non-authoritative; it cannot reserve seats, confirm bookings, process payments, or access another service's database. Future catalog integration uses owner APIs or events. Never send credentials, payment data, or unnecessary personal data to a model.

*(See Section 16 for which skill to read before working on each area.)*

---

## 7. Critical System Invariants

These rules are the **canonical source of truth for correctness**. Other sections may summarize them for context or quick reference, but must not redefine or weaken them.

**Booking**
- For a given `(showtimeId, seatId)`, at most one successful booking may own that seat.
- Booking correctness is enforced on the backend only. Frontend state must never be trusted for seat ownership. PostgreSQL is authoritative.

**Payment**
- A successful frontend redirect is not proof of successful payment. Payment status must be verified server-side.
- Payment operations and provider callbacks must be idempotent.

**Events**
- Kafka consumers must assume at-least-once delivery. Consumers handling business-critical events must be idempotent.
- Critical business state changes and their outgoing events must use the Transactional Outbox pattern.

**Database ownership**
- No service may directly access another service's database (see Section 5).

---

## 8. Backend Architecture

Use a simple package structure inside each Spring Boot service (ADR-012):

```text
com.cinema.<service>
├── controller/   # HTTP endpoints
├── service/      # Business logic and local transaction boundaries
├── entity/       # Service-owned JPA entities
├── repository/   # Spring Data repositories
├── dto/          # API request/response objects
├── exception/    # Exceptions and REST exception handlers
├── config/       # Spring configuration
├── filter/       # Request/trace filters
├── messaging/    # Kafka adapters and outbox relay
└── client/       # External/service API adapters
```

Create packages only when they contain real classes; stateless services and the gateway do not need entity/repository packages. Do not create abstractions without a real architectural reason. Controllers stay thin: validate HTTP input, call services, map responses. No business, transaction, or locking logic in controllers. Entities and repositories remain private to their owning service.

---

## 9. Database Rules

- PostgreSQL, with manual schema management on Supabase and service-owned reference DDL (ADR-013).
- Persistent environments must never rely on `spring.jpa.hibernate.ddl-auto=update`.
- Use database constraints to protect business invariants.
- Never use floating-point types for currency.

---

## 10. Event-Driven Architecture

Events represent completed business facts. Prefer past-tense, fact-like names:

```text
PaymentSucceeded
BookingConfirmed
SeatHoldExpired
```

Avoid command-like event names such as `UpdateBookingStatus` or `SetSeatAvailable`.

---

## 11. Frontend Architecture

Preferred structure:

```text
frontend/src/
├── api/
├── assets/
├── components/
├── features/
│   ├── auth/
│   ├── movies/
│   ├── cinemas/
│   ├── showtimes/
│   ├── booking/
│   ├── payment/
│   └── profile/
├── hooks/
├── layouts/
├── pages/
├── routes/
├── stores/
├── three/
├── types/
└── utils/
```

Use TanStack Query for server state; do not unnecessarily duplicate server data into global client (Zustand) state.

---

## 12. Three.js

Three.js is a progressive enhancement. Core booking functionality must remain usable without WebGL. Three.js must never be required for forms, authentication, seat reservation correctness, checkout, or payment.

---

## 13. Security

Never commit API keys, database passwords, JWT secrets, payment provider secrets, or other private credentials — use environment variables or a secret manager.

Never log passwords, raw JWT tokens, payment secrets, or sensitive provider credentials.

Authorization is enforced on the backend only; never rely on frontend role checks for security.

**Payment data handling:** never store raw card numbers, CVV, or other full cardholder data. `payment-service` stores only provider-issued tokens/transaction references. Any work touching stored payment data should be treated as PCI-DSS-sensitive by default — flag it explicitly rather than assuming it is fine.

---

## 14. Observability

Generate or propagate correlation IDs between services. Prefer structured logging, including identifiers such as `traceId`, `reservationId`, `bookingId`, `paymentId`, `showtimeId` where relevant. Never log sensitive credentials or payment secrets.

The architecture should remain compatible with OpenTelemetry and Prometheus, without requiring unnecessary monitoring complexity during early phases.

Application Prometheus export is currently removed at the project owner's request: no backend module declares `micrometer-registry-prometheus` or exposes `/actuator/prometheus`. Actuator health/info and structured trace logging remain available. Restore the registry, endpoint exposure, and monitoring provisioning when export is needed.

---

## 15. Testing

Tests must verify business invariants, not only HTTP status codes.

Keep verification proportional to the change. Prefer a build/lint and the smallest relevant checks; do not add test frameworks, download browser/model runtimes, or repeatedly run broad suites for routine scaffolding/dependency cleanup. Preserve existing critical booking/payment/database tests and run them when their behavior changes. Report checks not run and the reason.

- Backend tests are temporarily paused except in `ai-service` and `cinema-service`, whose admin/physical-layout/showtime tests use Spring Boot Test, JUnit Jupiter, AssertJ and Testcontainers PostgreSQL. Other modules preserve existing sources. `ai-service` restores focused structured-query, adapter and startup tests; enable them with `-Dmaven.test.skip=false`. Add specialized helpers only when a concrete test needs them. Restore relevant dependencies and enable tests before changing critical booking/payment/database behavior.
- Frontend: Playwright is the single runner (`npm test` and `npm run test:e2e`). MovieCard accessible-link coverage lives in `frontend/e2e/movie-card.spec.ts`; Vitest, jsdom, and Testing Library are not installed. Add another runner only when meaningful coverage needs it.
- Concurrency-sensitive booking tests must use real PostgreSQL behavior, not H2.
- AI tests must not call live providers or download models. Verify disabled-provider startup, OpenRouter configuration with a fake key and no inference, and denial of unsupported business requests. The temporary chat endpoint is unauthenticated; production authorization remains required.

---

## 16. Skill Routing

Specialized engineering instructions live under `skills/`. Before implementing a task, identify and read **all** relevant skills — a task may need more than one. This is the single skill index; do not duplicate these pointers elsewhere.

| Topic | Read |
|---|---|
| Service boundaries, new services, inter-service APIs, distributed workflows | `skills/microservice-architecture/SKILL.md` |
| Schema, migrations, indexes, constraints, transactions, locking | `skills/database-design/SKILL.md` |
| Seat availability, holds, booking, concurrency, expiration, double-booking prevention | `skills/booking-concurrency/SKILL.md` |
| Payment, provider integration, webhooks, refunds, idempotency | `skills/payment/SKILL.md` |
| Kafka, domain events, Saga, Outbox, consumers/producers | `skills/event-driven/SKILL.md` |
| React, frontend architecture, UI, UX, accessibility | `skills/frontend-ui/SKILL.md` |
| Three.js, React Three Fiber, 3D scenes, WebGL | `skills/threejs/SKILL.md` |
| Unit/integration/E2E tests, Testcontainers, concurrency tests | `skills/testing/SKILL.md` |
| Before marking any implementation task complete | `skills/code-review/SKILL.md` |

If a task sits between two skills' scope, read both. If no skill clearly matches, read the closest one and state that assumption rather than guessing silently.

### Ponytail

Ponytail and similar simplification/review tools are optimization layers, not architecture authorities. They may simplify implementation only when **Section 7 (Critical System Invariants)** and **Section 22 (Forbidden Patterns)** remain fully intact — do not restate those rules here; they apply regardless of tooling.

Run Ponytail, if at all, only after tests pass and `skills/code-review/SKILL.md` has been applied (see Section 20, step 10). Re-run affected tests after any simplification. Never accept a simplification solely because it reduces code volume.

---

## 17. Precedence When Sources Conflict

When repository instructions conflict, use the following precedence:

1. **Critical System Invariants** in Section 7.
2. **Accepted ADRs** under `docs/ADR/` for explicit architectural decisions.
3. **This `AGENTS.md`** for repository-wide rules and constraints.
4. **Relevant `SKILL.md` files** for task-specific implementation guidance.
5. **Other files under `docs/`** for descriptive architecture and design documentation.
6. General engineering conventions.

A lower-precedence source must never silently override a higher-precedence source.

An accepted ADR may refine implementation choices but must never weaken a Critical System Invariant.

If a conflict is found, follow the highest-precedence applicable source, flag the conflict in the task report, and reconcile the documents when appropriate.

---

## 18. Autonomy Boundaries

- Do not run database migrations against anything other than a local/dev environment without explicit confirmation.
- Do not merge pull requests or push directly to protected branches (e.g. `main`) without explicit confirmation.
- Do not delete or rewrite Kafka topics, Postgres data, or Redis state outside a local/dev environment.

When ambiguity materially affects correctness, security, data consistency, payment behavior, or irreversible architecture, follow the inspection order in Section 20 (steps 2–4) before deciding.

If the decision remains materially ambiguous and interactive clarification is available, ask before making an irreversible choice.

If clarification is not practical or the task is intended to run autonomously, choose the safest reversible option, preserve all Critical System Invariants, document the assumption in the task report, and continue with the smallest coherent implementation.

For lower-stakes ambiguity (naming, minor structuring), choose a repository-consistent default, state the assumption when useful, and proceed.

Never silently weaken a Critical System Invariant to resolve ambiguity.

---

## 19. Git & Commit Conventions

- Branch naming: `type/short-description` (e.g. `fix/seat-hold-race-condition`, `feat/refund-webhook`).
- Commit messages: short imperative summary line, optionally followed by a body explaining *why*, not just *what*.
- Keep commits scoped to one logical change; don't mix unrelated services in one commit.
- Do not include secrets, `.env` files, or credentials in any commit.

---

## 20. Task Workflow

Before implementing a task:

1. Read this `AGENTS.md`.
2. Identify affected architectural areas and inspect relevant accepted ADRs.
3. Identify relevant skills (Section 16) and read the required `SKILL.md` files.
4. Inspect other relevant architecture documentation.
5. Inspect the existing implementation and existing tests.
6. Identify which system invariants (Section 7) are affected.
7. Implement the smallest coherent change.
8. Add or update tests.
9. Run the relevant tests.
10. Review using `skills/code-review/SKILL.md`.
11. Optionally apply Ponytail review.

Do not modify architecture implicitly. If a change affects an important architectural decision, update or create an ADR (Section 21).

See Section 4 for current repository status before generating any new scaffolding.

---

## 21. Architecture Documentation

Important design decisions belong in:

```text
docs/
├── architecture.md
├── service-boundaries.md
├── database-design.md
├── booking-flow.md
├── concurrency.md
├── payment-flow.md
├── event-catalog.md
├── api-contracts.md
└── ADR/
```

Division of responsibility:
- `AGENTS.md` defines repository-wide rules and invariants
- accepted ADRs define explicit architectural decisions
- `SKILL.md` defines specialized implementation guidance
- other `docs/` files explain architecture and design

Avoid duplicating large amounts of information between these locations.

---

## 22. Forbidden Patterns — Quick Checklist

Do not:
- share databases between microservices, or perform cross-service SQL joins
- introduce distributed ACID transactions
- use Redis as the only seat-locking mechanism
- use in-memory Java locks for distributed booking correctness
- trust frontend booking or payment state
- remove payment idempotency
- place domain logic inside controllers
- publish critical domain events without the Outbox strategy
- create unnecessary microservices, or synchronous service chains without justification
- expose payment secrets to the frontend
- make core booking depend on Three.js or WebGL
- weaken concurrency guarantees merely to make tests pass
- let Ponytail or another simplification tool remove required correctness mechanisms

---

## 23. Decision Priority

When engineering trade-offs arise, prioritize:

```text
correctness
> data consistency
> security
> maintainability
> observability
> performance
> visual effects
```

An accepted ADR may refine a trade-off only when it does not violate a Critical System Invariant.

---

## 24. Definition of Done

A task is complete only when applicable requirements are satisfied: implementation complete, relevant tests pass, service boundaries remain valid, database migration included when necessary, concurrency invariants protected, idempotency preserved, architecture documentation updated when required, accepted ADRs remain consistent with the implementation, code review skill applied.

**Report scale:** match the report to the size of the change.
- Small, low-risk change (e.g. one validation rule, one bug fix): report `Changed` + `Tests` only.
- Anything touching booking, payment, concurrency, schema, Kafka/event semantics, security, service boundaries, or architecture: report all sections below in full.

### Changed
Files changed.

### Architecture
Architectural impact, if any.

### Database
Schema or migration changes, if any.

### Tests
Tests added or updated, and their results.

### Risks
Known risks or limitations.

### Follow-up
Recommended next step.
