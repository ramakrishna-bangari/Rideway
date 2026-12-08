package com.rideway.dispatch_service.service;

import com.rideway.dispatch_service.client.IdentityServiceClient;
import com.rideway.dispatch_service.client.RideServiceClient;
import com.rideway.dispatch_service.dto.response.LocationDto;
import com.rideway.dispatch_service.dto.response.RideDetailsResponse;
import com.rideway.dispatch_service.entity.DriverAvailability;
import com.rideway.dispatch_service.entity.RideOffer;
import com.rideway.dispatch_service.enums.DispatchAttemptOutcome;
import com.rideway.dispatch_service.enums.DriverAvailabilityStatus;
import com.rideway.dispatch_service.repository.DispatchAttemptRepository;
import com.rideway.dispatch_service.repository.DriverAvailabilityRepository;
import com.rideway.dispatch_service.repository.RideOfferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RideDispatchServiceTest {

    @Mock
    private RideServiceClient rideServiceClient;

    @Mock
    private IdentityServiceClient identityServiceClient;

    @Mock
    private DriverGeoLocationService driverGeoLocationService;

    @Mock
    private DriverAvailabilityService driverAvailabilityService;

    @Mock
    private DriverAvailabilityRepository availabilityRepository;

    @Mock
    private RideOfferRepository rideOfferRepository;

    @Mock
    private DispatchAttemptRepository dispatchAttemptRepository;

    @Mock
    private DispatchAttemptService dispatchAttemptService;

    @Mock
    private NotificationEventService notificationEventService;

    @InjectMocks
    private RideDispatchService rideDispatchService;

    private UUID rideId;
    private UUID riderId;
    private UUID driverId;

    @BeforeEach
    void setUp() {
        rideId = UUID.randomUUID();
        riderId = UUID.randomUUID();
        driverId = UUID.randomUUID();

        ReflectionTestUtils.setField(rideDispatchService, "searchRadiusKm", 10.0);
        ReflectionTestUtils.setField(rideDispatchService, "offerExpirySeconds", 60L);
        ReflectionTestUtils.setField(rideDispatchService, "maxDriverAttempts", 5);
        ReflectionTestUtils.setField(rideDispatchService, "internalServiceToken", "internal-token-2026");
    }

    @Test
    void testBikeRideMatchesMotoDriver() {
        RideDetailsResponse ride = buildRide("REQUESTED", "BIKE");
        DriverAvailability availability = DriverAvailability.builder()
                .driverId(driverId)
                .status(DriverAvailabilityStatus.AVAILABLE)
                .vehicleType("MOTO")
                .build();

        when(rideServiceClient.getRideDetails(rideId, "internal-token-2026")).thenReturn(ride);
        when(dispatchAttemptService.getTotalOffersSent(rideId)).thenReturn(0);
        when(dispatchAttemptService.getPreviouslyOfferedDrivers(rideId)).thenReturn(Set.of());
        when(driverGeoLocationService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of(new DriverGeoLocationService.NearbyDriverLocation(driverId.toString(), 1.4)));
        when(dispatchAttemptService.getNextAttemptNumber(rideId)).thenReturn(1);
        when(availabilityRepository.findByDriverId(driverId)).thenReturn(Optional.of(availability));
        when(identityServiceClient.isDriverEligible(driverId)).thenReturn(true);
        when(driverGeoLocationService.acquireDriverLock(eq(driverId.toString()), eq(rideId.toString()), any(Duration.class)))
                .thenReturn(true);
        when(driverAvailabilityService.reserveDriver(driverId, rideId)).thenReturn(true);

        rideDispatchService.dispatchRide(rideId);

        verify(rideOfferRepository).save(any(RideOffer.class));
        verify(dispatchAttemptService).recordAttempt(rideId, driverId, 1, DispatchAttemptOutcome.OFFERED, "Offer sent to driver");
        verify(notificationEventService).notifyDriverOfNewOffer(rideId, driverId);
    }

    @Test
    void testVehicleMismatchIsSkipped() {
        RideDetailsResponse ride = buildRide("REQUESTED", "CAB");
        DriverAvailability availability = DriverAvailability.builder()
                .driverId(driverId)
                .status(DriverAvailabilityStatus.AVAILABLE)
                .vehicleType("BIKE")
                .build();

        when(rideServiceClient.getRideDetails(rideId, "internal-token-2026")).thenReturn(ride);
        when(dispatchAttemptService.getTotalOffersSent(rideId)).thenReturn(0);
        when(dispatchAttemptService.getPreviouslyOfferedDrivers(rideId)).thenReturn(Set.of());
        when(driverGeoLocationService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of(new DriverGeoLocationService.NearbyDriverLocation(driverId.toString(), 0.9)));
        when(dispatchAttemptService.getNextAttemptNumber(rideId)).thenReturn(1);
        when(availabilityRepository.findByDriverId(driverId)).thenReturn(Optional.of(availability));

        rideDispatchService.dispatchRide(rideId);

        verify(driverAvailabilityService, never()).reserveDriver(any(), any());
        verify(rideOfferRepository, never()).save(any());
        verify(notificationEventService, never()).notifyDriverOfNewOffer(any(), any());
    }

    @Test
    void testLockedDriverIsSkipped() {
        RideDetailsResponse ride = buildRide("REQUESTED", "AUTO");
        DriverAvailability availability = DriverAvailability.builder()
                .driverId(driverId)
                .status(DriverAvailabilityStatus.AVAILABLE)
                .vehicleType("AUTO")
                .build();

        when(rideServiceClient.getRideDetails(rideId, "internal-token-2026")).thenReturn(ride);
        when(dispatchAttemptService.getTotalOffersSent(rideId)).thenReturn(0);
        when(dispatchAttemptService.getPreviouslyOfferedDrivers(rideId)).thenReturn(Set.of());
        when(driverGeoLocationService.findNearbyDrivers(anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of(new DriverGeoLocationService.NearbyDriverLocation(driverId.toString(), 0.6)));
        when(dispatchAttemptService.getNextAttemptNumber(rideId)).thenReturn(1);
        when(availabilityRepository.findByDriverId(driverId)).thenReturn(Optional.of(availability));
        when(identityServiceClient.isDriverEligible(driverId)).thenReturn(true);
        when(driverGeoLocationService.acquireDriverLock(eq(driverId.toString()), eq(rideId.toString()), any(Duration.class)))
                .thenReturn(false);

        rideDispatchService.dispatchRide(rideId);

        verify(driverAvailabilityService, never()).reserveDriver(any(), any());
        verify(rideOfferRepository, never()).save(any());
    }

    @Test
    void testAlreadyAcceptedRideIsIgnored() {
        RideDetailsResponse ride = buildRide("ACCEPTED", "AUTO");
        when(rideServiceClient.getRideDetails(rideId, "internal-token-2026")).thenReturn(ride);

        rideDispatchService.dispatchRide(rideId);

        verify(driverGeoLocationService, never()).findNearbyDrivers(anyDouble(), anyDouble(), anyDouble());
        verify(rideOfferRepository, never()).save(any());
        verify(dispatchAttemptService, never()).recordAttempt(any(), any(), anyInt(), any(), anyString());
    }

    private RideDetailsResponse buildRide(String status, String vehicleType) {
        LocationDto pickup = LocationDto.builder()
                .latitude(new BigDecimal("18.0005"))
                .longitude(new BigDecimal("79.5583"))
                .address("Hanamkonda Bus Stand")
                .build();
        LocationDto drop = LocationDto.builder()
                .latitude(new BigDecimal("17.9784"))
                .longitude(new BigDecimal("79.6002"))
                .address("Warangal Railway Station")
                .build();
        return new RideDetailsResponse(
                rideId,
                riderId,
                null,
                pickup,
                drop,
                new BigDecimal("5.2"),
                new BigDecimal("68"),
                status,
                vehicleType,
                "Ramakrishna",
                "9848011223"
        );
    }
}
