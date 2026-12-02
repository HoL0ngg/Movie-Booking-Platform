# Admin and Cinema Manager workspace

The shared workspace uses the existing `/admin` light layout and visual system. Authentication is accepted for `ADMIN` and `CINEMA_MANAGER`; backend authorization remains authoritative.

| Route | ADMIN | CINEMA_MANAGER |
|---|---|---|
| `/admin` | System demo overview | Assigned-cinema overview from cinema-service data |
| `/admin/movies` | Movie catalog administration | Denied |
| `/admin/cinemas` | Browse and manage all cinemas | Assigned cinema, its rooms, and physical seats only |
| `/admin/showtimes`, `/admin/publishing` | Manage all or selected cinema schedules | Assigned cinema schedules only |
| `/admin/bookings`, `/admin/payments` | Read-only demo fixtures | Denied; fixtures are not owner-scoped production data |
| `/admin/cinema-managers` | Create accounts and assign, move, or revoke cinema assignment | Denied |

The Cinema Manager sidebar hides all other Admin functions. Direct frontend routes redirect, and service APIs independently enforce role and assignment. A manager account must have the `CINEMA_MANAGER` role and one cinema assignment. Cinema-service owns the assignment; auth-service owns the account and role. Creating the account and assigning it are separate local transactions, so the Admin page supports completing assignment after an account was created if the second request fails.

Cinema Manager schedule edits reuse the current cinema-service APIs and published movie catalog. Dashboard data is fetched from owner APIs; no global demo bookings or payments are shown. Bookings and payments remain read-only demo data for Admin and are intentionally unavailable to managers until owner-scoped read APIs exist.

For an existing database, review and apply `services/cinema-service/src/main/resources/db/cinema-manager-single-assignment-upgrade.sql` after confirming there are no duplicate `user_id` assignments. Do not replay the full reference schema.
