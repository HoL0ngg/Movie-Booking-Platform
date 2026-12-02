package com.cinema.cinema.service;

import com.cinema.cinema.dto.AdminAuditoriumResponse;
import com.cinema.cinema.dto.CinemaResponse;
import com.cinema.cinema.dto.PhysicalSeatDto;
import com.cinema.cinema.dto.SaveAuditoriumRequest;
import com.cinema.cinema.dto.SaveCinemaRequest;
import com.cinema.cinema.dto.SaveSeatLayoutRequest;
import com.cinema.cinema.entity.AuditoriumEntity;
import com.cinema.cinema.exception.CinemaException;
import com.cinema.cinema.repository.AuditoriumRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class CinemaManagerWorkspaceService {
    private final CinemaAuthorizationService authorization;
    private final CinemaManagementService management;
    private final AuditoriumRepository auditoriums;

    public CinemaManagerWorkspaceService(CinemaAuthorizationService authorization,
                                         CinemaManagementService management,
                                         AuditoriumRepository auditoriums) {
        this.authorization = authorization;
        this.management = management;
        this.auditoriums = auditoriums;
    }

    public CinemaResponse cinema(Jwt jwt) {
        return management.getCinema(authorization.assignedCinemaId(jwt));
    }

    public CinemaResponse updateCinema(Jwt jwt, SaveCinemaRequest request) {
        UUID cinemaId = authorization.assignedCinemaId(jwt);
        return management.saveCinema(cinemaId, request);
    }

    public List<AdminAuditoriumResponse> auditoriums(Jwt jwt) {
        return management.listAuditoriums(authorization.assignedCinemaId(jwt));
    }

    public AdminAuditoriumResponse createAuditorium(Jwt jwt, SaveAuditoriumRequest request) {
        return management.createAuditorium(authorization.assignedCinemaId(jwt), request);
    }

    public AdminAuditoriumResponse renameAuditorium(Jwt jwt, UUID auditoriumId, SaveAuditoriumRequest request) {
        requireOwnedAuditorium(jwt, auditoriumId);
        return management.renameAuditorium(auditoriumId, request);
    }

    public List<PhysicalSeatDto> seats(Jwt jwt, UUID auditoriumId) {
        requireOwnedAuditorium(jwt, auditoriumId);
        return management.getSeats(auditoriumId);
    }

    public List<PhysicalSeatDto> saveSeats(Jwt jwt, UUID auditoriumId, SaveSeatLayoutRequest request) {
        requireOwnedAuditorium(jwt, auditoriumId);
        return management.saveSeats(auditoriumId, request);
    }

    private void requireOwnedAuditorium(Jwt jwt, UUID auditoriumId) {
        UUID assignedCinema = authorization.assignedCinemaId(jwt);
        AuditoriumEntity auditorium = auditoriums.findById(auditoriumId)
                .orElseThrow(() -> new CinemaException(HttpStatus.NOT_FOUND, "AUDITORIUM_NOT_FOUND",
                        "The requested auditorium was not found."));
        if (!assignedCinema.equals(auditorium.getCinemaId())) {
            throw new CinemaException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not manage this auditorium.");
        }
    }
}
