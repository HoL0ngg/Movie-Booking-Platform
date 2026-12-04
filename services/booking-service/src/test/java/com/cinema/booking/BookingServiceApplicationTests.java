package com.cinema.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.cinema.booking.common.JsonUtils;
import com.cinema.booking.dto.StaffBookingPage;
import com.cinema.booking.inbox.PaymentEventConsumer;
import com.cinema.booking.messaging.EventEnvelope;
import com.cinema.booking.messaging.EventTypes;
import com.cinema.booking.messaging.PaymentPayload;
import com.cinema.booking.service.BookingService;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "auth.jwt.secret=booking-integration-tests-only-signing-key",
        "cinema.outbox.enabled=false",
        "cinema.expiry.enabled=false",
        "spring.kafka.bootstrap-servers=127.0.0.1:1"
})
@ActiveProfiles("test")
class BookingServiceApplicationTests {

    private static final String JWT_SECRET = "booking-integration-tests-only-signing-key";
    private static final UUID MANAGER_CINEMA = UUID.randomUUID();
    private static final UUID MANAGER = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();
    private static final String CANCEL_REQUEST = """
            {"reason":"CUSTOMER_REQUEST"}
            """;
    private static final AtomicReference<String> ASSIGNMENT_TOKEN = new AtomicReference<>();
    private static final HttpServer CINEMA = startCinema();

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6-alpine3.24")
            .withDatabaseName("cinema_booking_test")
            .withInitScript("db/schema.sql");

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PaymentEventConsumer paymentEvents;

    @Autowired
    private BookingService bookingService;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void cinemaProperties(DynamicPropertyRegistry properties) {
        properties.add("cinema.catalog.base-url", () -> "http://127.0.0.1:" + CINEMA.getAddress().getPort());
    }

    @AfterAll
    static void stopCinema() {
        CINEMA.stop(0);
    }

    @Test
    void contextLoadsWithOwnedDomainSchema() {
        assertThat(applicationContext.containsBean("securityFilterChain")).isTrue();
    }

    @Test
    void staffListingEnforcesTheCinemaAssignmentBeforePagination() throws Exception {
        var first = pendingBooking(MANAGER_CINEMA, 2);
        var second = pendingBooking(MANAGER_CINEMA, 1);
        var other = pendingBooking(UUID.randomUUID(), 0);
        String url = "/api/v1/admin/bookings";
        String managerToken = token(MANAGER, "CINEMA_MANAGER");
        ASSIGNMENT_TOKEN.set(managerToken);
        assertThat(get(url, null).statusCode()).isEqualTo(401);
        assertThat(get(url, token(UUID.randomUUID(), "CUSTOMER")).statusCode()).isEqualTo(403);
        assertThat(get(url, token(UUID.randomUUID(), "CINEMA_MANAGER")).statusCode()).isEqualTo(403);

        var manager = get(url + "?size=1&cinemaId=" + other.cinemaId(), managerToken);
        assertThat(manager.statusCode()).isEqualTo(200);
        assertThat(manager.headers().firstValue("Cache-Control")).contains("no-store");
        var firstPage = JsonUtils.fromJson(manager.body(), StaffBookingPage.class);
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(firstPage.items()).singleElement().satisfies(item -> {
            assertThat(item.bookingId()).isEqualTo(second.bookingId());
            assertThat(item.cinemaId()).isEqualTo(MANAGER_CINEMA);
            assertThat(item.paymentId()).isNull();
            assertThat(item.seats()).singleElement().satisfies(seat -> assertThat(seat.seatLabel()).isEqualTo("A1"));
        });
        var secondPage = JsonUtils.fromJson(
                get(url + "?page=1&size=1&status=PAYMENT_PENDING", managerToken).body(), StaffBookingPage.class);
        assertThat(secondPage.hasNext()).isFalse();
        assertThat(secondPage.items()).singleElement().satisfies(item ->
                assertThat(item.bookingId()).isEqualTo(first.bookingId()));
        var filtered = JsonUtils.fromJson(get(url + "?status=CONFIRMED", managerToken).body(), StaffBookingPage.class);
        assertThat(filtered.items()).isEmpty();

        var admin = JsonUtils.fromJson(get(url, token(ADMIN, "ADMIN")).body(), StaffBookingPage.class);
        assertThat(admin.items()).anySatisfy(item -> {
            assertThat(item.bookingId()).isEqualTo(other.bookingId());
            assertThat(item.paymentId()).isEqualTo(other.paymentId());
        });
        assertThat(get(url + "?size=51", managerToken).statusCode()).isEqualTo(400);
    }

    @Test
    void cancellationReleasesOnlyOwnedSeatsAndLatePaymentCannotResellThem() throws Exception {
        var pending = pendingBooking(UUID.randomUUID(), 0);
        String admin = token(ADMIN, "ADMIN");
        assertThat(cancel(pending, token(MANAGER, "CINEMA_MANAGER"), CANCEL_REQUEST)).isEqualTo(403);
        assertThat(cancel(pending, admin, "{\"reason\":\"arbitrary\"}")).isEqualTo(400);
        assertThat(bookingStatus(pending)).isEqualTo("PAYMENT_PENDING");
        assertThat(cancel(pending, admin, CANCEL_REQUEST)).isEqualTo(204);
        assertThat(cancel(pending, admin, CANCEL_REQUEST)).isEqualTo(204);
        assertThat(bookingStatus(pending)).isEqualTo("CANCELLED");
        assertThat(jdbc().queryForObject("SELECT status FROM reservations WHERE id = ?", String.class,
                pending.reservationId())).isEqualTo("RELEASED");
        assertThat(jdbc().queryForList("""
                SELECT status FROM showtime_seats WHERE showtime_id = ?
                AND reservation_id IS NULL AND booking_id IS NULL AND hold_expires_at IS NULL
                """, String.class, pending.showtimeId())).containsExactly("AVAILABLE");
        assertThat(jdbc().queryForList("""
                SELECT payload ->> 'reasonCode' FROM outbox_events WHERE event_type = 'BookingCancelled'
                AND aggregate_id = ? AND payload ->> 'actorUserId' = ?
                """, String.class, pending.bookingId(), ADMIN.toString())).containsExactly("CUSTOMER_REQUEST");
        assertThat(jdbc().queryForList("""
                SELECT event_type FROM outbox_events WHERE aggregate_id = ?
                """, String.class, pending.reservationId())).containsExactly("ReservationReleased");

        UUID nextReservation = UUID.randomUUID();
        jdbc().update("""
                INSERT INTO reservations (id, showtime_id, user_id, status, hold_expires_at, created_at, updated_at)
                VALUES (?, ?, ?, 'HELD', now() + interval '10 minutes', now(), now())
                """, nextReservation, pending.showtimeId(), UUID.randomUUID());
        jdbc().update("""
                UPDATE showtime_seats SET status = 'HELD', reservation_id = ?, hold_expires_at = now() + interval '10 minutes'
                WHERE showtime_id = ?
                """, nextReservation, pending.showtimeId());
        var payload = new PaymentPayload(pending.paymentId(), pending.bookingId(), pending.reservationId(),
                100000, "VND", "vnpay", null);
        var event = new EventEnvelope(UUID.randomUUID(), EventTypes.PAYMENT_SUCCEEDED, 1, pending.paymentId(),
                Instant.now().toString(), "late-staff-cancel", JsonUtils.readTree(JsonUtils.toJson(payload)));
        String message = JsonUtils.toJson(event);
        paymentEvents.onMessage(message);
        paymentEvents.onMessage(message);

        assertThat(bookingStatus(pending)).isEqualTo("CANCELLED");
        assertThat(jdbc().queryForObject("""
                SELECT reservation_id FROM showtime_seats WHERE showtime_id = ? AND status = 'HELD'
                """, UUID.class, pending.showtimeId())).isEqualTo(nextReservation);
        assertThat(jdbc().queryForList("""
                SELECT payload ->> 'paymentId' FROM outbox_events WHERE event_type = 'BookingConfirmationFailed'
                AND aggregate_id = ?
                """, String.class, pending.reservationId())).containsExactly(pending.paymentId().toString());
    }

    @Test
    void cancellationRejectsAnAlreadyConfirmedBooking() throws Exception {
        var pending = pendingBooking(UUID.randomUUID(), 0);
        assertThat(bookingService.confirmForPayment(pending.bookingId(), pending.reservationId(), pending.paymentId(),
                100000, "VND", "vnpay")).isNull();
        assertThat(cancel(pending, token(ADMIN, "ADMIN"), CANCEL_REQUEST)).isEqualTo(409);
        assertThat(bookingStatus(pending)).isEqualTo("CONFIRMED");
        assertThat(jdbc().queryForObject("""
                SELECT status FROM showtime_seats WHERE showtime_id = ? AND booking_id = ?
                """, String.class, pending.showtimeId(), pending.bookingId())).isEqualTo("SOLD");
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }

    private String bookingStatus(PendingBooking booking) {
        return jdbc().queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, booking.bookingId());
    }

    private PendingBooking pendingBooking(UUID cinema, int ageSeconds) {
        var ids = new PendingBooking(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), cinema);
        UUID user = UUID.randomUUID();
        UUID seat = UUID.randomUUID();
        JdbcTemplate jdbc = jdbc();
        jdbc.update("""
                INSERT INTO showtime_snapshots
                  (showtime_id, cinema_id, auditorium_id, movie_id, starts_at, sales_close_at, currency,
                   status, snapshot_version, created_at, updated_at)
                VALUES (?, ?, ?, ?, now() + interval '1 day', now() + interval '20 hours',
                        'VND', 'PUBLISHED', 1, now(), now())
                """, ids.showtimeId(), cinema, UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("""
                INSERT INTO reservations (id, showtime_id, user_id, status, hold_expires_at, created_at, updated_at)
                VALUES (?, ?, ?, 'PAYMENT_PENDING', now() + interval '10 minutes', now(), now())
                """, ids.reservationId(), ids.showtimeId(), user);
        jdbc.update("""
                INSERT INTO bookings (id, reservation_id, showtime_id, user_id, payment_id, amount_minor,
                                      currency, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 100000, 'VND', 'PAYMENT_PENDING',
                        now() - (? * interval '1 second'), now())
                """, ids.bookingId(), ids.reservationId(), ids.showtimeId(), user, ids.paymentId(), ageSeconds);
        jdbc.update("""
                INSERT INTO showtime_seats
                  (showtime_id, seat_id, seat_label, seat_type, price_minor, status, reservation_id,
                   booking_id, hold_expires_at, version, created_at, updated_at)
                VALUES (?, ?, 'A1', 'STANDARD', 100000, 'PAYMENT_PENDING', ?, ?,
                        now() + interval '10 minutes', 0, now(), now())
                """, ids.showtimeId(), seat, ids.reservationId(), ids.bookingId());
        jdbc.update("""
                INSERT INTO reservation_seats (reservation_id, showtime_id, seat_id, price_minor, created_at)
                VALUES (?, ?, ?, 100000, now())
                """, ids.reservationId(), ids.showtimeId(), seat);
        return ids;
    }

    private HttpResponse<String> get(String path, String token) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET(), token);
    }

    private int cancel(PendingBooking booking, String token, String body) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(
                "http://127.0.0.1:" + port + "/api/v1/admin/bookings/" + booking.bookingId() + "/cancel"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)), token).statusCode();
    }

    private HttpResponse<String> send(HttpRequest.Builder request, String token) throws IOException, InterruptedException {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.timeout(Duration.ofSeconds(8)).build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private static String token(UUID userId, String role) throws JOSEException {
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
                .subject(userId.toString()).issuer("cinema-auth-service")
                .expirationTime(Date.from(Instant.now().plusSeconds(3600))).claim("roles", List.of(role)).build());
        token.sign(new MACSigner(JWT_SECRET));
        return token.serialize();
    }

    private static HttpServer startCinema() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/v1/manager/cinema", request -> {
                try (request) {
                    String expected = "Bearer " + ASSIGNMENT_TOKEN.get();
                    if (!expected.equals(request.getRequestHeaders().getFirst("Authorization"))) {
                        request.sendResponseHeaders(403, -1);
                        return;
                    }
                    byte[] body = ("{\"id\":\"" + MANAGER_CINEMA + "\"}").getBytes(StandardCharsets.UTF_8);
                    request.getResponseHeaders().set("Content-Type", "application/json");
                    request.sendResponseHeaders(200, body.length);
                    request.getResponseBody().write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot start cinema assignment fixture", failure);
        }
    }

    private record PendingBooking(UUID bookingId, UUID showtimeId, UUID reservationId, UUID paymentId, UUID cinemaId) {
    }

    @Test
    void seatLockAndUniqueSaleAreEnforcedByPostgres() throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        UUID showtime = UUID.randomUUID();
        UUID seat = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID reservation = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO showtime_snapshots
                  (showtime_id, cinema_id, auditorium_id, movie_id, starts_at, sales_close_at,
                   currency, status, snapshot_version, created_at, updated_at)
                VALUES (?, ?, ?, ?, now() + interval '1 day', now() + interval '20 hours',
                        'VND', 'PUBLISHED', 1, now(), now())
                """, showtime, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("""
                INSERT INTO showtime_seats
                  (showtime_id, seat_id, seat_label, seat_type, price_minor, status,
                   version, created_at, updated_at)
                VALUES (?, ?, 'A1', 'STANDARD', 100000, 'AVAILABLE', 0, now(), now())
                """, showtime, seat);
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE showtime_seats SET status = 'SOLD' WHERE showtime_id = ? AND seat_id = ?",
                showtime, seat)).isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("""
                INSERT INTO reservations
                  (id, showtime_id, user_id, status, hold_expires_at, created_at, updated_at)
                VALUES (?, ?, ?, 'HELD', now() + interval '10 minutes', now(), now())
                """, reservation, showtime, user);

        try (Connection first = dataSource.getConnection(); Connection second = dataSource.getConnection()) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            String lockSql = "SELECT status FROM showtime_seats WHERE showtime_id = ? AND seat_id = ? FOR UPDATE";
            try (PreparedStatement lock = first.prepareStatement(lockSql)) {
                lock.setObject(1, showtime);
                lock.setObject(2, seat);
                try (var result = lock.executeQuery()) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getString(1)).isEqualTo("AVAILABLE");
                }
            }
            try (PreparedStatement hold = first.prepareStatement("""
                    UPDATE showtime_seats
                    SET status = 'HELD', reservation_id = ?, hold_expires_at = now() + interval '10 minutes',
                        version = version + 1, updated_at = now()
                    WHERE showtime_id = ? AND seat_id = ?
                    """)) {
                hold.setObject(1, reservation);
                hold.setObject(2, showtime);
                hold.setObject(3, seat);
                assertThat(hold.executeUpdate()).isEqualTo(1);
            }
            try (Statement timeout = second.createStatement()) {
                timeout.execute("SET LOCAL lock_timeout = '250ms'");
            }
            assertThatThrownBy(() -> {
                try (PreparedStatement blocked = second.prepareStatement(lockSql)) {
                    blocked.setObject(1, showtime);
                    blocked.setObject(2, seat);
                    blocked.executeQuery();
                }
            }).isInstanceOf(SQLException.class)
                    .satisfies(error -> assertThat(((SQLException) error).getSQLState()).isEqualTo("55P03"));
            second.rollback();
            first.commit();
        }
        assertThat(jdbc.queryForObject(
                "SELECT status FROM showtime_seats WHERE showtime_id = ? AND seat_id = ?",
                String.class, showtime, seat)).isEqualTo("HELD");

        UUID booking = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO bookings
                  (id, reservation_id, showtime_id, user_id, payment_id, amount_minor,
                   currency, status, confirmed_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 100000, 'VND', 'CONFIRMED', now(), now(), now())
                """, booking, reservation, showtime, user, UUID.randomUUID());
        jdbc.update("""
                UPDATE showtime_seats SET status = 'SOLD', booking_id = ?,
                  hold_expires_at = NULL, version = version + 1, updated_at = now()
                WHERE showtime_id = ? AND seat_id = ?
                """, booking, showtime, seat);
        jdbc.update("UPDATE reservations SET status = 'CONFIRMED', updated_at = now() WHERE id = ?", reservation);
        jdbc.update("""
                INSERT INTO booking_items (id, booking_id, showtime_id, seat_id, price_minor, created_at)
                VALUES (?, ?, ?, ?, 100000, now())
                """, UUID.randomUUID(), booking, showtime, seat);
        UUID secondReservation = UUID.randomUUID();
        UUID secondBooking = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO reservations
                  (id, showtime_id, user_id, status, hold_expires_at, created_at, updated_at)
                VALUES (?, ?, ?, 'RELEASED', now() + interval '10 minutes', now(), now())
                """, secondReservation, showtime, UUID.randomUUID());
        jdbc.update("""
                INSERT INTO bookings
                  (id, reservation_id, showtime_id, user_id, payment_id, amount_minor,
                   currency, status, created_at, updated_at)
                SELECT ?, id, showtime_id, user_id, ?, 100000, 'VND', 'CANCELLED', now(), now()
                FROM reservations WHERE id = ?
                """, secondBooking, UUID.randomUUID(), secondReservation);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO booking_items (id, booking_id, showtime_id, seat_id, price_minor, created_at)
                VALUES (?, ?, ?, ?, 100000, now())
                """, UUID.randomUUID(), secondBooking, showtime, seat))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
