# Admin and Cinema Manager workspace

The shared workspace uses the existing `/admin` light layout and visual system. Authentication is accepted for `ADMIN` and `CINEMA_MANAGER`; backend authorization remains authoritative.

| Route | ADMIN | CINEMA_MANAGER |
|---|---|---|
| `/admin` | System demo overview | Assigned-cinema overview from cinema-service data |
| `/admin/movies` | Movie catalog administration | Denied |
| `/admin/cinemas` | Browse and manage all cinemas | Assigned cinema, its rooms, and physical seats only |
| `/admin/showtimes` | Manage cinema schedules, newest created first | Assigned cinema schedules only |
| `/admin/tickets` | View ticket orders and their payment details; cancel pending orders | View ticket orders for the assigned cinema |
| `/admin/cinema-managers` | Create accounts and assign, move, or revoke cinema assignment | Denied |

The Cinema Manager sidebar hides all other Admin functions. Direct frontend routes redirect, and service APIs independently enforce role and assignment. A manager account must have the `CINEMA_MANAGER` role and one cinema assignment. Cinema-service owns the assignment; auth-service owns the account and role. Creating the account and assigning it are separate local transactions, so the Admin page supports completing assignment after an account was created if the second request fails.

Cinema Manager schedule edits reuse the cinema-service APIs and published movie catalog. Search by movie title when creating a showtime. The former `/admin/publishing` URL redirects to `/admin/showtimes`.

Ticket management retrieves orders from booking-service. Cinema Manager access is read-only and scoped by the current assignment verified on the backend. Admin can open an order to retrieve its payment status from payment-service, and can cancel a pending order with a reason. Booking and payment states reflect their respective services. The former `/admin/bookings` and `/admin/payments` URLs redirect to `/admin/tickets`. Admin overview figures remain demo data.

For an existing database, review and apply `services/cinema-service/src/main/resources/db/cinema-manager-single-assignment-upgrade.sql` after confirming there are no duplicate `user_id` assignments. Do not replay the full reference schema.
