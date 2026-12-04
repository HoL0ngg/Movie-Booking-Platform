package com.cinema.ai.dto;

import java.util.List;

public record ChatResponse(String message, List<ChatCard> cards) {
    public ChatResponse(String message) {
        this(message, List.of());
    }
}
