package com.rideway.dispatch_service.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rideway.dispatch_service.client.RideServiceClient;
import com.rideway.dispatch_service.config.KafkaConsumerConfig;
import com.rideway.dispatch_service.dto.event.RideDomainEvent;
import com.rideway.dispatch_service.service.DriverAvailabilityService;
import com.rideway.dispatch_service.service.NotificationEventService;
import com.rideway.dispatch_service.service.RideDispatchService;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringJUnitConfig(classes = {
        KafkaConsumerConfig.class,
        RideEventConsumer.class,
        NotificationEventProducer.class,
        DispatchKafkaIntegrationTest.TestKafkaConfig.class
})
@EmbeddedKafka(
        partitions = 3,
        topics = {"ride-events", "ride-events.DLT", "notification-events", "notification-events.DLT"},
        brokerProperties = {
                "offsets.topic.replication.factor=1",
                "transaction.state.log.replication.factor=1",
                "transaction.state.log.min.isr=1"
        }
)
@TestPropertySource(properties = {
        "app.kafka.topics.ride-events=ride-events",
        "app.kafka.topics.notification-events=notification-events",
        "spring.kafka.consumer.group-id=dispatch-service-group",
        "app.services.ride.internal-service-token=test-internal-token",
        "app.services.notification.base-url="
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DispatchKafkaIntegrationTest {

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;

    @Autowired
    private NotificationEventProducer notificationEventProducer;

    @Autowired
    private RideDispatchService rideDispatchService;

    @Autowired
    private NotificationEventService notificationEventService;

    @Autowired
    private RideServiceClient rideServiceClient;

    @Autowired
    private DriverAvailabilityService driverAvailabilityService;

    @Autowired
    private KafkaListenerEndpointRegistry listenerRegistry;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @BeforeEach
    void resetMocks() {
        reset(rideDispatchService, notificationEventService, rideServiceClient, driverAvailabilityService);
        for (MessageListenerContainer container : listenerRegistry.getListenerContainers()) {
            ContainerTestUtils.waitForAssignment(container, embeddedKafkaBroker.getPartitionsPerTopic());
        }
    }

    @Test
    void testExpectedTopicsHaveThreePartitions() throws Exception {
        try (AdminClient admin = AdminClient.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString()
        ))) {
            List<String> expected = List.of("ride-events", "ride-events.DLT", "notification-events", "notification-events.DLT");
            Map<String, TopicDescription> descriptions = admin.describeTopics(expected).allTopicNames().get(10, TimeUnit.SECONDS);
            for (String topic : expected) {
                assertTrue(descriptions.containsKey(topic));
                assertEquals(3, descriptions.get(topic).partitions().size());
            }
        }
    }

    @Test
    void testRideRequestedEventIsPublishedAndConsumedEndToEnd() throws Exception {
        UUID rideId = UUID.randomUUID();
        RideDomainEvent event = RideDomainEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_REQUESTED")
                .rideId(rideId)
                .occurredAt(Instant.now())
                .build();

        String json = objectMapper.writeValueAsString(event);
        SendResult<String, Object> sendResult = kafkaTemplate.send("ride-events", rideId.toString(), json).get(10, TimeUnit.SECONDS);
        assertNotNull(sendResult.getRecordMetadata());

        verify(rideDispatchService, timeout(8000).times(1)).dispatchRide(rideId);

        List<ConsumerRecord<String, String>> dltRecords = pollTopic("ride-events.DLT", "dlt-check-" + UUID.randomUUID(), Duration.ofSeconds(2));
        boolean matchesThisRide = dltRecords.stream().anyMatch(r -> rideId.toString().equals(r.key()));
        assertFalse(matchesThisRide);
    }

    @Test
    void testNotificationEventProducerPublishesJsonWithKey() throws Exception {
        UUID rideId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();

        notificationEventProducer.publishNotification(
                "RIDE_ASSIGNED",
                rideId,
                List.of(riderId),
                "Driver Assigned",
                "Driver is on the way"
        );

        List<ConsumerRecord<String, String>> records = pollForMatchingRecord(
                "notification-events",
                "notif-verify-" + UUID.randomUUID(),
                rideId.toString(),
                Duration.ofSeconds(10)
        );
        assertFalse(records.isEmpty());
        JsonNode json = objectMapper.readTree(records.get(0).value());
        assertEquals("RIDE_ASSIGNED", json.get("eventType").asText());
        assertEquals(rideId.toString(), json.get("rideId").asText());
    }

    @Test
    void testBatchPublishingAndSameKeyPartitionOrdering() throws Exception {
        UUID sharedRideId = UUID.randomUUID();
        Set<Integer> sharedKeyPartitions = new HashSet<>();

        for (int i = 0; i < 6; i++) {
            RideDomainEvent event = RideDomainEvent.builder()
                    .eventId(UUID.randomUUID())
                    .eventType("RIDE_REQUESTED")
                    .rideId(sharedRideId)
                    .occurredAt(Instant.now())
                    .build();
            SendResult<String, Object> res = kafkaTemplate.send("ride-events", sharedRideId.toString(), objectMapper.writeValueAsString(event))
                    .get(10, TimeUnit.SECONDS);
            sharedKeyPartitions.add(res.getRecordMetadata().partition());
        }

        assertEquals(1, sharedKeyPartitions.size());
        verify(rideDispatchService, timeout(10000).times(6)).dispatchRide(sharedRideId);

        List<UUID> distinctIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UUID id = UUID.randomUUID();
            distinctIds.add(id);
            RideDomainEvent event = RideDomainEvent.builder()
                    .eventId(UUID.randomUUID())
                    .eventType("RIDE_REQUESTED")
                    .rideId(id)
                    .occurredAt(Instant.now())
                    .build();
            kafkaTemplate.send("ride-events", id.toString(), objectMapper.writeValueAsString(event)).get(10, TimeUnit.SECONDS);
        }

        for (UUID id : distinctIds) {
            verify(rideDispatchService, timeout(10000).times(1)).dispatchRide(id);
        }
    }

    @Test
    void testRetriesAndDltRoutingWithOriginalHeadersOnProcessingFailure() throws Exception {
        UUID failingRideId = UUID.randomUUID();
        doThrow(new RuntimeException("Simulated downstream dispatch error"))
                .when(rideDispatchService).dispatchRide(failingRideId);

        RideDomainEvent event = RideDomainEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_REQUESTED")
                .rideId(failingRideId)
                .occurredAt(Instant.now())
                .build();

        SendResult<String, Object> sendResult = kafkaTemplate.send("ride-events", failingRideId.toString(), objectMapper.writeValueAsString(event))
                .get(10, TimeUnit.SECONDS);
        int expectedPartition = sendResult.getRecordMetadata().partition();

        verify(rideDispatchService, timeout(15000).times(3)).dispatchRide(failingRideId);

        List<ConsumerRecord<String, String>> dltRecords = pollForMatchingRecord(
                "ride-events.DLT",
                "dlt-reader-" + UUID.randomUUID(),
                failingRideId.toString(),
                Duration.ofSeconds(10)
        );
        assertEquals(1, dltRecords.size());

        ConsumerRecord<String, String> dltRecord = dltRecords.get(0);
        assertEquals(expectedPartition, dltRecord.partition());
        assertTrue(dltRecord.value().contains(failingRideId.toString()));

        Header origTopic = dltRecord.headers().lastHeader("kafka_dlt-original-topic");
        Header origException = dltRecord.headers().lastHeader("kafka_dlt-exception-message");
        assertNotNull(origTopic);
        assertEquals("ride-events", new String(origTopic.value(), StandardCharsets.UTF_8));
        assertNotNull(origException);
        assertTrue(new String(origException.value(), StandardCharsets.UTF_8).contains("Simulated downstream dispatch error"));
    }

    @Test
    void testMalformedPayloadSkipsRetriesAndRoutesToDlt() throws Exception {
        String key = "malformed-" + UUID.randomUUID();
        SendResult<String, Object> sendResult = kafkaTemplate.send("ride-events", key, "NOT_VALID_JSON")
                .get(10, TimeUnit.SECONDS);

        verify(rideDispatchService, after(1500).never()).dispatchRide(any());
        List<ConsumerRecord<String, String>> dltRecords = pollForMatchingRecord(
                "ride-events.DLT",
                "malformed-dlt-check-" + UUID.randomUUID(),
                key,
                Duration.ofSeconds(10)
        );
        assertEquals(1, dltRecords.size());
        ConsumerRecord<String, String> dltRecord = dltRecords.get(0);
        assertEquals(sendResult.getRecordMetadata().partition(), dltRecord.partition());
        assertEquals("NOT_VALID_JSON", dltRecord.value());
        Header origTopic = dltRecord.headers().lastHeader("kafka_dlt-original-topic");
        assertNotNull(origTopic);
        assertEquals("ride-events", new String(origTopic.value(), StandardCharsets.UTF_8));
    }

    @Test
    void testCommittedOffsetsAndMessagePersistenceAndReplayAfterContainerRestart() throws Exception {
        UUID rideBeforeRestart = UUID.randomUUID();
        RideDomainEvent firstEvent = RideDomainEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_REQUESTED")
                .rideId(rideBeforeRestart)
                .occurredAt(Instant.now())
                .build();
        SendResult<String, Object> firstMeta = kafkaTemplate.send("ride-events", rideBeforeRestart.toString(), objectMapper.writeValueAsString(firstEvent))
                .get(10, TimeUnit.SECONDS);
        verify(rideDispatchService, timeout(8000).times(1)).dispatchRide(rideBeforeRestart);

        try (AdminClient admin = AdminClient.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString()
        ))) {
            TopicPartition tp = new TopicPartition("ride-events", firstMeta.getRecordMetadata().partition());
            Map<TopicPartition, OffsetAndMetadata> offsets = admin.listConsumerGroupOffsets("dispatch-service-group")
                    .partitionsToOffsetAndMetadata().get(10, TimeUnit.SECONDS);
            assertTrue(offsets.containsKey(tp));
            assertTrue(offsets.get(tp).offset() > firstMeta.getRecordMetadata().offset());
        }

        MessageListenerContainer container = listenerRegistry.getListenerContainers().iterator().next();
        container.stop();

        UUID rideWhileStopped = UUID.randomUUID();
        RideDomainEvent queuedEvent = RideDomainEvent.builder()
                .eventId(UUID.randomUUID())
                .eventType("RIDE_REQUESTED")
                .rideId(rideWhileStopped)
                .occurredAt(Instant.now())
                .build();
        kafkaTemplate.send("ride-events", rideWhileStopped.toString(), objectMapper.writeValueAsString(queuedEvent))
                .get(10, TimeUnit.SECONDS);

        verify(rideDispatchService, after(1000).never()).dispatchRide(rideWhileStopped);

        container.start();
        verify(rideDispatchService, timeout(10000).times(1)).dispatchRide(rideWhileStopped);

        List<ConsumerRecord<String, String>> replayed = pollForMatchingRecord(
                "ride-events",
                "isolated-replay-group-" + UUID.randomUUID(),
                rideBeforeRestart.toString(),
                Duration.ofSeconds(10)
        );
        assertFalse(replayed.isEmpty());
    }

    private List<ConsumerRecord<String, String>> pollTopic(String topic, String groupId, Duration timeout) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = createRawConsumer(groupId)) {
            consumer.subscribe(Collections.singletonList(topic));
            long deadline = System.currentTimeMillis() + timeout.toMillis();
            while (System.currentTimeMillis() < deadline) {
                ConsumerRecords<String, String> recs = consumer.poll(Duration.ofMillis(200));
                recs.forEach(found::add);
            }
        }
        return found;
    }

    private List<ConsumerRecord<String, String>> pollForMatchingRecord(String topic, String groupId, String expectedKey, Duration timeout) {
        List<ConsumerRecord<String, String>> matched = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = createRawConsumer(groupId)) {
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

    private KafkaConsumer<String, String> createRawConsumer(String groupId) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new KafkaConsumer<>(props);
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
            props.put(ConsumerConfig.GROUP_ID_CONFIG, "dispatch-service-group");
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
        public RideDispatchService rideDispatchService() {
            return Mockito.mock(RideDispatchService.class);
        }

        @Bean
        public NotificationEventService notificationEventService() {
            return Mockito.mock(NotificationEventService.class);
        }

        @Bean
        public RideServiceClient rideServiceClient() {
            return Mockito.mock(RideServiceClient.class);
        }

        @Bean
        public DriverAvailabilityService driverAvailabilityService() {
            return Mockito.mock(DriverAvailabilityService.class);
        }
    }
}
