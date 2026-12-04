package com.cinema.booking.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.booking.client.CinemaAssignmentClient;
import com.cinema.booking.dto.CancelStaffBookingRequest;
import com.cinema.booking.dto.StaffBookingPage;
import com.cinema.booking.service.BookingService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

@RestController
@RequestMapping("/api/v1/admin/bookings")
public class StaffBookingController {
    private final BookingService bookings;
    private final CinemaAssignmentClient cinemaAssignment;

    public StaffBookingController(BookingService bookings, CinemaAssignmentClient cinemaAssignment) {
        this.bookings = bookings;
        this.cinemaAssignment = cinemaAssignment;
    }

    @GetMapping
    public ResponseEntity<StaffBookingPage> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size,
            @RequestParam(required = false)
            @Pattern(regexp = "PAYMENT_PENDING|CONFIRMED|CANCELLED|REFUND_PENDING|REFUNDED") String status) {
        var roles = jwt.getClaimAsStringList("roles");
        UUID cinemaId = roles.contains("ADMIN") ? null : cinemaAssignment.requireAssignedCinema(jwt);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(bookings.listStaffBookings(cinemaId, status, page, size));
    }

    @PostMapping("/{bookingId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID bookingId,
            @Valid @RequestBody CancelStaffBookingRequest request) {
        bookings.cancelPendingAsStaff(bookingId, UUID.fromString(jwt.getSubject()), request.reason());
    }
}
