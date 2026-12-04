package com.cinema.booking.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StaffBookingPage(List<Item> items, int page, boolean hasNext) {
    public record Item(UUID bookingId, UUID showtimeId, UUID movieId, UUID cinemaId, UUID paymentId,
            String status, long amountMinor, String currency, Instant createdAt, Instant confirmedAt,
            Instant showtimeStartsAt, List<ReservedSeat> seats) {
    }
}
