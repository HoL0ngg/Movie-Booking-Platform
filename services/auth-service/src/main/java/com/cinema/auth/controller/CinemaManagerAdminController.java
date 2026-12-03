package com.cinema.auth.controller;

import com.cinema.auth.dto.CinemaManagerAccountResponse;
import com.cinema.auth.dto.CreateCinemaManagerRequest;
import com.cinema.auth.service.AuthService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/cinema-manager-accounts")
public class CinemaManagerAdminController {
    private final AuthService authService;

    public CinemaManagerAdminController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    public List<CinemaManagerAccountResponse> list() {
        return authService.listCinemaManagers();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CinemaManagerAccountResponse create(@Valid @RequestBody CreateCinemaManagerRequest request) {
        return authService.createCinemaManager(request);
    }
}
