package com.cinema.auth.dto;

import java.util.List;

public record MeResponse(String id, String email, List<String> roles,
                         boolean hasPassword, boolean googleLinked) {
}