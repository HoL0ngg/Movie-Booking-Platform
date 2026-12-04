package com.cinema.ai.dto;

import java.time.Instant;
import java.util.UUID;

/** A navigable preview assembled from public movie and showtime responses. */
public record ChatCard(UUID movieId, String title, String posterUrl, Integer durationMinutes, Showtime showtime) {
    public record Showtime(UUID id, String cinemaName, Instant startsAt, String timeZone) {
    }
}
