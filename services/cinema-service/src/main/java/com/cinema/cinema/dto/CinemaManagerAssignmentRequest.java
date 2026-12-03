package com.cinema.cinema.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CinemaManagerAssignmentRequest(@NotNull UUID cinemaId, @NotNull UUID userId) {
}
