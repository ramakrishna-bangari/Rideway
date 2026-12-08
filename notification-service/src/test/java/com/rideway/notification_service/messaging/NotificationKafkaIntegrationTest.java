package com.rideway.notification_service.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rideway.notification_service.config.KafkaConsumerConfig;
import com.rideway.notification_service.dto.event.NotificationEvent;
import com.rideway.notification_service.service.NotificationService;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringJUnitConfig(classes = {
        KafkaConsumerConfig.class,
        NotificationEventConsumer.class,
        NotificationKafkaIntegrationTest.TestKafkaConfig.class
})
@EmbeddedKafka(
        partitions = 3,
        topics = {"notification-events", "notification-events.DLT"},
        brokerProperties = {
                "offsets.topic.replication.factor=1",
                "transaction.state.log.replication.factor=1",
                "transaction.state.log.min.isr=1"
        }
)
@TestPropertySource(properties = {
        "app.kafka.topics.notification-events=notification-events",
        "spring.kafka.consumer.group-id=notification-service-group"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationKafkaIntegrationTest {

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private KafkaListenerEndpointRegistry listenerRegistry;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @BeforeEach
    void resetMocks() {
        reset(notificationService);
        for (MessageListenerContainer container : listenerRegistry.getListenerContainers()) {
            ContainerTestUtils.waitForAssignment(container, embeddedKafkaBroker.getPartitionsPerTopic());
        }
    }

    @Test
    void testNotificationEventIsConsumedAndNotSentToDlt() throws Exception {
        UUID rideId = UUID.randomUUID();
        UUID recipientId = UUID.randomUUID();
        NotificationEvent event = NotificationEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_ASSIGNED")
                .rideId(rideId)
                .recipientIds(List.of(recipientId))
                .title("Driver Assigned")
                .message("Driver is arriving")
                .occurredAt(Instant.now())
                .build();

        kafkaTemplate.send("notification-events", rideId.toString(), objectMapper.writeValueAsString(event))
                .get(10, TimeUnit.SECONDS);

        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(notificationService, timeout(8000).times(1)).processNotificationEvent(captor.capture());
        assertEquals(rideId, captor.getValue().getRideId());
        assertEquals("RIDE_ASSIGNED", captor.getValue().getEventType());

        List<ConsumerRecord<String, String>> dltRecords = pollForMatchingRecord(
                "notification-events.DLT",
                "notif-dlt-none-" + UUID.randomUUID(),
                rideId.toString(),
                Duration.ofSeconds(2)
        );
        assertTrue(dltRecords.isEmpty());
    }

    @Test
    void testInvalidJsonTriggersIllegalArgumentExceptionAndSkipsRetriesToDlt() throws Exception {
        String key = "bad-json-" + UUID.randomUUID();
        SendResult<String, Object> sendResult = kafkaTemplate.send("notification-events", key, "{not-valid-json")
                .get(10, TimeUnit.SECONDS);

        verify(notificationService, after(1500).never()).processNotificationEvent(any());

        List<ConsumerRecord<String, String>> dltRecords = pollForMatchingRecord(
                "notification-events.DLT",
                "notif-dlt-bad-" + UUID.randomUUID(),
                key,
                Duration.ofSeconds(10)
        );
        assertEquals(1, dltRecords.size());

        ConsumerRecord<String, String> dlt = dltRecords.get(0);
        assertEquals(sendResult.getRecordMetadata().partition(), dlt.partition());
        assertEquals("{not-valid-json", dlt.value());
        Header origTopic = dlt.headers().lastHeader("kafka_dlt-original-topic");
        assertNotNull(origTopic);
        assertEquals("notification-events", new String(origTopic.value(), StandardCharsets.UTF_8));
    }

    @Test
    void testProcessingRuntimeExceptionRetriesTwiceThenRoutesToDlt() throws Exception {
        UUID failingRideId = UUID.randomUUID();
        doThrow(new RuntimeException("Simulated notification DB error"))
                .when(notificationService)
                .processNotificationEvent(argThat(e -> e != null && failingRideId.equals(e.getRideId())));

        NotificationEvent event = NotificationEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_COMPLETED")
                .rideId(failingRideId)
                .recipientIds(List.of(UUID.randomUUID()))
                .title("Trip Completed")
                .message("Thank you")
                .occurredAt(Instant.now())
                .build();

        kafkaTemplate.send("notification-events", failingRideId.toString(), objectMapper.writeValueAsString(event))
                .get(10, TimeUnit.SECONDS);

        verify(notificationService, timeout(15000).times(3))
                .processNotificationEvent(argThat(e -> e != null && failingRideId.equals(e.getRideId())));

        List<ConsumerRecord<String, String>> dltRecords = pollForMatchingRecord(
                "notification-events.DLT",
                "notif-dlt-fail-" + UUID.randomUUID(),
                failingRideId.toString(),
                Duration.ofSeconds(10)
        );
        assertEquals(1, dltRecords.size());
        assertFalse(dltRecords.isEmpty());
        Header origEx = dltRecords.get(0).headers().lastHeader("kafka_dlt-exception-message");
        assertNotNull(origEx);
        assertTrue(new String(origEx.value(), StandardCharsets.UTF_8).contains("Simulated notification DB error"));
    }

    private List<ConsumerRecord<String, String>> pollForMatchingRecord(String topic, String groupId, String expectedKey, Duration timeout) {
        List<ConsumerRecord<String, String>> matched = new ArrayList<>();
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(Collections.singletonList(topic));
            long deadline = System.currentTimeMillis() + timeout.toMillis();
            while (System.currentTimeMillis() < deadline && matched.isEmpty()) {
                ConsumerRecords<String, String> recs = consumer.poll(Duration.ofMillis(200));
                for (ConsumerRecord<String, String> rec : recs) {
                    if (expectedKey.equals(rec.key())) {
                        matched.add(rec);
                    }
                }
            }
        }
        return matched;
    }

    @Configuration
    @EnableKafka
    static class TestKafkaConfig {

        @Autowired
        private EmbeddedKafkaBroker embeddedKafkaBroker;

        @Bean
        public ProducerFactory<String, Object> producerFactory() {
            Map<String, Object> props = new HashMap<>();
            props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString());
            props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            return new DefaultKafkaProducerFactory<>(props);
        }

        @Bean
        public KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> producerFactory) {
            return new KafkaTemplate<>(producerFactory);
        }

        @Bean
        public ConsumerFactory<String, String> consumerFactory() {
            Map<String, Object> props = new HashMap<>();
            props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString());
            props.put(ConsumerConfig.GROUP_ID_CONFIG, "notification-service-group");
            props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
            props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
            props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
            props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
            return new DefaultKafkaConsumerFactory<>(props);
        }

        @Bean
        public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
                ConsumerFactory<String, String> consumerFactory,
                CommonErrorHandler kafkaErrorHandler
        ) {
            ConcurrentKafkaListenerContainerFactory<String, String> factory = new ConcurrentKafkaListenerContainerFactory<>();
            factory.setConsumerFactory(consumerFactory);
            factory.setCommonErrorHandler(kafkaErrorHandler);
            factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
            return factory;
        }

        @Bean
        public NotificationService notificationService() {
            return Mockito.mock(NotificationService.class);
        }
    }
}
