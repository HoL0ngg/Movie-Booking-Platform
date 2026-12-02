package com.cinema.cinema.service;

import com.cinema.cinema.dto.CinemaManagerAssignmentRequest;
import com.cinema.cinema.dto.CinemaManagerAssignmentResponse;
import com.cinema.cinema.entity.CinemaManagerEntity;
import com.cinema.cinema.exception.CinemaException;
import com.cinema.cinema.repository.CinemaManagerRepository;
import com.cinema.cinema.repository.CinemaRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CinemaManagerAssignmentService {
    private final CinemaManagerRepository assignments;
    private final CinemaRepository cinemas;
    private final CinemaAuthorizationService authorization;

    public CinemaManagerAssignmentService(CinemaManagerRepository assignments, CinemaRepository cinemas,
                                          CinemaAuthorizationService authorization) {
        this.assignments = assignments;
        this.cinemas = cinemas;
        this.authorization = authorization;
    }

    @Transactional(readOnly = true)
    public List<CinemaManagerAssignmentResponse> list(Jwt jwt) {
        authorization.assertAdmin(jwt);
        return assignments.findAll().stream().map(CinemaManagerAssignmentService::response).toList();
    }

    @Transactional
    public CinemaManagerAssignmentResponse assign(Jwt jwt, CinemaManagerAssignmentRequest request) {
        authorization.assertAdmin(jwt);
        if (!cinemas.existsById(request.cinemaId())) {
            throw new CinemaException(HttpStatus.NOT_FOUND, "CINEMA_NOT_FOUND", "Cinema was not found.");
        }
        CinemaManagerEntity existing = assignments.findByUserId(request.userId()).orElse(null);
        if (existing != null && existing.getCinemaId().equals(request.cinemaId())) return response(existing);
        if (existing != null) {
            assignments.delete(existing);
            assignments.flush();
        }
        CinemaManagerEntity assignment = new CinemaManagerEntity(request.cinemaId(), request.userId(), Instant.now());
        try {
            return response(assignments.saveAndFlush(assignment));
        } catch (DataIntegrityViolationException exception) {
            throw new CinemaException(HttpStatus.CONFLICT, "MANAGER_ASSIGNMENT_CONFLICT",
                    "The account already has a cinema assignment or the cinema is unavailable.");
        }
    }

    @Transactional
    public void unassign(Jwt jwt, UUID userId) {
        authorization.assertAdmin(jwt);
        assignments.findByUserId(userId).ifPresent(assignments::delete);
    }

    private static CinemaManagerAssignmentResponse response(CinemaManagerEntity assignment) {
        return new CinemaManagerAssignmentResponse(assignment.getCinemaId(), assignment.getUserId(), assignment.getAssignedAt());
    }
}
