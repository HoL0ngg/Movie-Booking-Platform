package com.cinema.booking.repository;

import com.cinema.booking.entity.BookingEntity;
import com.cinema.booking.entity.ShowtimeSnapshotEntity;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<BookingEntity, UUID> {

    Optional<BookingEntity> findByReservationId(UUID reservationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BookingEntity b where b.reservationId = :reservationId")
    Optional<BookingEntity> lockByReservationId(@Param("reservationId") UUID reservationId);

    Optional<BookingEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<BookingEntity> findByPaymentIdAndUserId(UUID paymentId, UUID userId);

    @Query("select b.reservationId from BookingEntity b where b.id = :id")
    Optional<UUID> findReservationIdById(@Param("id") UUID id);

    List<BookingEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @Query("""
            select b as booking, s as showtime from BookingEntity b
            join ShowtimeSnapshotEntity s on s.showtimeId = b.showtimeId
            where s.cinemaId = coalesce(:cinemaId, s.cinemaId)
              and b.status = coalesce(:status, b.status)
            order by b.createdAt desc, b.id desc
            """)
    Slice<StaffBookingRow> findStaffBookings(@Param("cinemaId") UUID cinemaId,
            @Param("status") String status, Pageable pageable);

    interface StaffBookingRow {
        BookingEntity getBooking();
        ShowtimeSnapshotEntity getShowtime();
    }
}
