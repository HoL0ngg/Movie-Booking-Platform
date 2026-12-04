package com.cinema.booking.messaging;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

public record BookingCancelledPayload(
                UUID bookingId,
                UUID reservationId,
                UUID paymentId,
                UUID userId,
                UUID showtimeId,
                List<UUID> seatIds,
                String reasonCode,
                Instant cancelledAt,
                long amountMinor,
                String currency,
                @JsonInclude(JsonInclude.Include.NON_NULL) UUID actorUserId) {

    public BookingCancelledPayload(UUID bookingId, UUID reservationId, UUID paymentId, UUID userId,
            UUID showtimeId, List<UUID> seatIds, String reasonCode, Instant cancelledAt,
            long amountMinor, String currency) {
        this(bookingId, reservationId, paymentId, userId, showtimeId, seatIds, reasonCode, cancelledAt,
                amountMinor, currency, null);
    }
}
