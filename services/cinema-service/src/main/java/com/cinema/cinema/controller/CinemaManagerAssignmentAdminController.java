package com.cinema.cinema.controller;

import com.cinema.cinema.dto.CinemaManagerAssignmentRequest;
import com.cinema.cinema.dto.CinemaManagerAssignmentResponse;
import com.cinema.cinema.service.CinemaManagerAssignmentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/cinema-manager-assignments")
public class CinemaManagerAssignmentAdminController {
    private final CinemaManagerAssignmentService assignments;

    public CinemaManagerAssignmentAdminController(CinemaManagerAssignmentService assignments) {
        this.assignments = assignments;
    }

    @GetMapping
    public List<CinemaManagerAssignmentResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return assignments.list(jwt);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CinemaManagerAssignmentResponse assign(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody CinemaManagerAssignmentRequest request) {
        return assignments.assign(jwt, request);
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unassign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
        assignments.unassign(jwt, userId);
    }
}
