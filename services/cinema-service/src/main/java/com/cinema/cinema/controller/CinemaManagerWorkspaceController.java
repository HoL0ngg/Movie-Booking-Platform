package com.cinema.cinema.controller;

import com.cinema.cinema.dto.AdminAuditoriumResponse;
import com.cinema.cinema.dto.CinemaResponse;
import com.cinema.cinema.dto.PhysicalSeatDto;
import com.cinema.cinema.dto.SaveAuditoriumRequest;
import com.cinema.cinema.dto.SaveCinemaRequest;
import com.cinema.cinema.dto.SaveSeatLayoutRequest;
import com.cinema.cinema.service.CinemaManagerWorkspaceService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/manager/cinema")
public class CinemaManagerWorkspaceController {
    private final CinemaManagerWorkspaceService workspace;

    public CinemaManagerWorkspaceController(CinemaManagerWorkspaceService workspace) {
        this.workspace = workspace;
    }

    @GetMapping
    public CinemaResponse cinema(@AuthenticationPrincipal Jwt jwt) { return workspace.cinema(jwt); }

    @PutMapping
    public CinemaResponse updateCinema(@AuthenticationPrincipal Jwt jwt,
                                       @Valid @RequestBody SaveCinemaRequest request) {
        return workspace.updateCinema(jwt, request);
    }

    @GetMapping("/auditoriums")
    public List<AdminAuditoriumResponse> auditoriums(@AuthenticationPrincipal Jwt jwt) {
        return workspace.auditoriums(jwt);
    }

    @PostMapping("/auditoriums")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminAuditoriumResponse createAuditorium(@AuthenticationPrincipal Jwt jwt,
                                                    @Valid @RequestBody SaveAuditoriumRequest request) {
        return workspace.createAuditorium(jwt, request);
    }

    @PutMapping("/auditoriums/{id}")
    public AdminAuditoriumResponse renameAuditorium(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                    @Valid @RequestBody SaveAuditoriumRequest request) {
        return workspace.renameAuditorium(jwt, id, request);
    }

    @GetMapping("/auditoriums/{id}/seats")
    public List<PhysicalSeatDto> seats(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return workspace.seats(jwt, id);
    }

    @PutMapping("/auditoriums/{id}/seats")
    public List<PhysicalSeatDto> saveSeats(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                           @Valid @RequestBody SaveSeatLayoutRequest request) {
        return workspace.saveSeats(jwt, id, request);
    }
}
