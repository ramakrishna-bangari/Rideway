package com.rideway.notification_service.service;

import com.rideway.notification_service.dto.NotificationResponse;
import com.rideway.notification_service.dto.event.NotificationEvent;
import com.rideway.notification_service.entity.Notification;
import com.rideway.notification_service.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository repository;

    @Mock
    private NotificationDeliveryService deliveryService;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void testTransientOfferSkipsDatabase() {
        UUID recipientId = UUID.randomUUID();
        UUID rideId = UUID.randomUUID();
        NotificationEvent event = NotificationEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("NEW_RIDE_OFFER")
                .rideId(rideId)
                .recipientIds(List.of(recipientId))
                .title("New Ride Offer")
                .message("Pickup at Hanamkonda Chowrasta")
                .occurredAt(Instant.now())
                .build();

        notificationService.processNotificationEvent(event);

        verify(repository, never()).save(any());
        verify(deliveryService).deliver(eq(recipientId), any(NotificationResponse.class));
    }

    @Test
    void testRideAssignedIsSavedAndSent() {
        UUID eventId = UUID.randomUUID();
        UUID recipientId = UUID.randomUUID();
        UUID rideId = UUID.randomUUID();
        NotificationEvent event = NotificationEvent.builder()
                .eventId(eventId)
                .eventType("RIDE_ASSIGNED")
                .rideId(rideId)
                .recipientIds(List.of(recipientId))
                .title("Driver Assigned")
                .message("Krishna is arriving in 4 minutes")
                .occurredAt(Instant.now())
                .build();

        Notification saved = Notification.builder()
                .id(UUID.randomUUID())
                .eventId(eventId.toString())
                .recipientId(recipientId)
                .rideId(rideId)
                .eventType("RIDE_ASSIGNED")
                .title("Driver Assigned")
                .message("Krishna is arriving in 4 minutes")
                .read(false)
                .createdAt(Instant.now())
                .build();

        when(repository.existsByEventIdAndRecipientId(eventId.toString(), recipientId)).thenReturn(false);
        when(repository.save(any(Notification.class))).thenReturn(saved);

        notificationService.processNotificationEvent(event);

        verify(repository).save(any(Notification.class));
        verify(deliveryService).deliver(eq(recipientId), any(NotificationResponse.class));
    }

    @Test
    void testMarkNotificationAsRead() {
        UUID notificationId = UUID.randomUUID();
        UUID recipientId = UUID.randomUUID();
        Notification notification = Notification.builder()
                .id(notificationId)
                .eventId("evt-901")
                .recipientId(recipientId)
                .rideId(UUID.randomUUID())
                .eventType("RIDE_COMPLETED")
                .title("Trip Completed")
                .message("Thank you for riding with RideWay")
                .read(false)
                .createdAt(Instant.now())
                .build();

        when(repository.findByIdAndRecipientId(notificationId, recipientId)).thenReturn(Optional.of(notification));

        NotificationResponse response = notificationService.markAsRead(notificationId, recipientId);

        assertTrue(response.read());
        verify(repository).save(notification);
    }

    @Test
    void testInvalidEventThrowsError() {
        NotificationEvent invalid = NotificationEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_ASSIGNED")
                .recipientIds(List.of(UUID.randomUUID()))
                .title("")
                .message("Body")
                .build();

        assertThrows(IllegalArgumentException.class, () -> notificationService.processNotificationEvent(invalid));
    }
}
