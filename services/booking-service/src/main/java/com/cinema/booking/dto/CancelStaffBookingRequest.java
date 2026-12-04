package com.cinema.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CancelStaffBookingRequest(
        @NotBlank @Pattern(regexp = "CUSTOMER_REQUEST|CHECKOUT_ISSUE|OTHER") String reason) {
}
