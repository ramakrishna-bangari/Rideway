package com.rideway.dispatch_service.repository;

import com.rideway.dispatch_service.entity.DriverAvailability;
import com.rideway.dispatch_service.enums.DriverAvailabilityStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DriverAvailabilityRepository
        extends JpaRepository<DriverAvailability, UUID> {

    Optional<DriverAvailability> findByDriverId(UUID driverId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DriverAvailability d WHERE d.driverId = :driverId")
    Optional<DriverAvailability> findByDriverIdForUpdate(@Param("driverId") UUID driverId);

    Optional<DriverAvailability> findByActiveRideId(UUID activeRideId);

    List<DriverAvailability> findAllByStatus(
            DriverAvailabilityStatus status
    );
}
