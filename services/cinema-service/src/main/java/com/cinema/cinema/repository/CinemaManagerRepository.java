package com.cinema.cinema.repository;

import com.cinema.cinema.entity.CinemaManagerEntity;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CinemaManagerRepository extends JpaRepository<CinemaManagerEntity, CinemaManagerEntity.Key> {
    boolean existsByCinemaIdAndUserId(UUID cinemaId, UUID userId);
    List<CinemaManagerEntity> findAllByUserId(UUID userId);
    Optional<CinemaManagerEntity> findByUserId(UUID userId);
    boolean existsByUserId(UUID userId);
}
