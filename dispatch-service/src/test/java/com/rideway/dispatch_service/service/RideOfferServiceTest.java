package com.rideway.dispatch_service.service;

import com.rideway.dispatch_service.client.IdentityServiceClient;
import com.rideway.dispatch_service.client.RideServiceClient;
import com.rideway.dispatch_service.dto.request.AssignDriverRequest;
import com.rideway.dispatch_service.dto.response.IdentityDriverResponse;
import com.rideway.dispatch_service.dto.response.RideDetailsResponse;
import com.rideway.dispatch_service.entity.RideOffer;
import com.rideway.dispatch_service.enums.DispatchAttemptOutcome;
import com.rideway.dispatch_service.enums.RideOfferStatus;
import com.rideway.dispatch_service.repository.RideOfferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RideOfferServiceTest {

    @Mock
    private RideOfferRepository rideOfferRepository;

    @Mock
    private DriverAvailabilityService availabilityService;

    @Mock
    private DispatchAttemptService attemptService;

    @Mock
    private IdentityServiceClient identityServiceClient;

    @Mock
    private RideServiceClient rideServiceClient;

    @Mock
    private NotificationEventService notificationEventService;

    @Mock
    private DispatchRetryService dispatchRetryService;

    @InjectMocks
    private RideOfferService rideOfferService;

    private UUID offerId;
    private UUID rideId;
    private UUID driverId;
    private UUID riderId;

    @BeforeEach
    void setUp() {
        offerId = UUID.randomUUID();
        rideId = UUID.randomUUID();
        driverId = UUID.randomUUID();
        riderId = UUID.randomUUID();
        ReflectionTestUtils.setField(rideOfferService, "internalServiceToken", "internal-token-2026");
    }

    @Test
    void testAcceptOfferAssignsDriver() {
        RideOffer offer = RideOffer.builder()
                .id(offerId)
                .rideId(rideId)
                .driverId(driverId)
                .status(RideOfferStatus.PENDING)
                .offeredAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(45))
                .attemptNumber(1)
                .build();

        UUID secondDriverId = UUID.randomUUID();
        RideOffer otherOffer = RideOffer.builder()
                .id(UUID.randomUUID())
                .rideId(rideId)
                .driverId(secondDriverId)
                .status(RideOfferStatus.PENDING)
                .offeredAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(45))
                .attemptNumber(2)
                .build();

        RideDetailsResponse ride = new RideDetailsResponse(
                rideId, riderId, null, null, null,
                new BigDecimal("4.8"), new BigDecimal("45"), "REQUESTED", "BIKE", "Ram", "9848022334"
        );
        IdentityDriverResponse driverInfo = new IdentityDriverResponse(
                driverId, "Krishna", "krishna@gmail.com", "9848033445",
                "TS03EL4512", null, "APPROVED", true, "BIKE", "TS03EL4512"
        );

        when(rideOfferRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));
        when(rideServiceClient.getRideDetails(rideId, "internal-token-2026")).thenReturn(ride);
        when(identityServiceClient.getDriverDetails(driverId)).thenReturn(driverInfo);
        when(rideOfferRepository.findByRideIdAndStatus(rideId, RideOfferStatus.PENDING)).thenReturn(List.of(offer, otherOffer));

        rideOfferService.acceptOffer(offerId, driverId);

        assertEquals(RideOfferStatus.ACCEPTED, offer.getStatus());
        assertEquals(RideOfferStatus.CANCELLED, otherOffer.getStatus());
        verify(rideServiceClient).assignDriver(eq(rideId), any(AssignDriverRequest.class), eq("internal-token-2026"));
        verify(availabilityService).confirmDriverAssignment(driverId, rideId);
        verify(availabilityService).releaseReservation(secondDriverId, rideId);
        verify(attemptService).recordAttempt(rideId, driverId, 1, DispatchAttemptOutcome.ACCEPTED, "Driver accepted the offer and assignment succeeded");
    }

    @Test
    void testWrongDriverCannotAcceptOffer() {
        RideOffer offer = RideOffer.builder()
                .id(offerId)
                .rideId(rideId)
                .driverId(driverId)
                .status(RideOfferStatus.PENDING)
                .offeredAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(45))
                .attemptNumber(1)
                .build();

        when(rideOfferRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));

        assertThrows(SecurityException.class, () -> rideOfferService.acceptOffer(offerId, UUID.randomUUID()));
        verify(rideServiceClient, never()).assignDriver(any(), any(), any());
    }

    @Test
    void testExpiredOfferCannotBeAccepted() {
        RideOffer offer = RideOffer.builder()
                .id(offerId)
                .rideId(rideId)
                .driverId(driverId)
                .status(RideOfferStatus.PENDING)
                .offeredAt(Instant.now().minusSeconds(120))
                .expiresAt(Instant.now().minusSeconds(5))
                .attemptNumber(1)
                .build();

        when(rideOfferRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));

        assertThrows(IllegalStateException.class, () -> rideOfferService.acceptOffer(offerId, driverId));
        verify(rideServiceClient, never()).assignDriver(any(), any(), any());
    }
}
