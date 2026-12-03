package com.cinema.cinema.dto;

import java.time.Instant;
import java.util.UUID;

public record CinemaManagerAssignmentResponse(UUID cinemaId, UUID userId, Instant assignedAt) {
}
