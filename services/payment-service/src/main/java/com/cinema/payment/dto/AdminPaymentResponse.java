package com.cinema.payment.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminPaymentResponse(
        UUID paymentId,
        UUID bookingId,
        String status,
        long amountMinor,
        String currency,
        Instant createdAt,
        Instant updatedAt) {
}
