package com.rideway.ride.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rideway.ride.config.KafkaProducerConfig;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringJUnitConfig(classes = {
        KafkaProducerConfig.class,
        RideEventProducer.class,
        RideEventProducerTest.TestConfig.class
})
@EmbeddedKafka(
        partitions = 3,
        topics = {"ride-events", "notification-events"},
        brokerProperties = {
                "offsets.topic.replication.factor=1",
                "transaction.state.log.replication.factor=1",
                "transaction.state.log.min.isr=1"
        }
)
@TestPropertySource(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "KAFKA_SECURITY_PROTOCOL=PLAINTEXT",
        "app.kafka.topics.ride-events=ride-events",
        "app.kafka.topics.notification-events=notification-events",
        "app.services.dispatch.base-url=",
        "app.services.notification.base-url="
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RideEventProducerTest {

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private RideEventProducer producer;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void testPublishRideRequestedReachesEmbeddedKafkaWithKey() throws Exception {
        UUID rideId = UUID.randomUUID();
        producer.publishRideRequested(rideId).join();

        List<ConsumerRecord<String, String>> records = pollForKey("ride-events", "ride-pub-check-" + UUID.randomUUID(), rideId.toString());
        assertEquals(1, records.size());
        JsonNode json = objectMapper.readTree(records.get(0).value());
        assertEquals("RIDE_REQUESTED", json.get("eventType").asText());
        assertEquals(rideId.toString(), json.get("rideId").asText());
        assertNotNull(json.get("eventId").asText());
        assertNotNull(json.get("occurredAt").asText());
    }

    @Test
    void testPublishRideCancelledReachesEmbeddedKafkaWithKey() throws Exception {
        UUID rideId = UUID.randomUUID();
        producer.publishRideCancelled(rideId).join();

        List<ConsumerRecord<String, String>> records = pollForKey("ride-events", "ride-cancel-check-" + UUID.randomUUID(), rideId.toString());
        assertEquals(1, records.size());
        JsonNode json = objectMapper.readTree(records.get(0).value());
        assertEquals("RIDE_CANCELLED", json.get("eventType").asText());
        assertEquals(rideId.toString(), json.get("rideId").asText());
    }

    @Test
    void testPublishRideRequestedNotificationReachesNotificationTopic() throws Exception {
        UUID rideId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();
        producer.publishRideRequestedNotification(rideId, riderId).join();

        List<ConsumerRecord<String, String>> records = pollForKey("notification-events", "ride-notif-check-" + UUID.randomUUID(), rideId.toString());
        assertEquals(1, records.size());
        JsonNode json = objectMapper.readTree(records.get(0).value());
        assertEquals("RIDE_REQUESTED", json.get("eventType").asText());
        assertEquals(rideId.toString(), json.get("rideId").asText());
        assertEquals(riderId.toString(), json.get("recipientIds").get(0).asText());
    }

    @Test
    void testKafkaProducerConfigUsesIdempotentAcksAllAndPlaintextWithoutSsl() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("KAFKA_SECURITY_PROTOCOL", "PLAINTEXT")
                .withProperty("KAFKA_SSL_TRUSTSTORE_LOCATION", "/nonexistent/ca.pem");
        KafkaProducerConfig config = new KafkaProducerConfig(env);
        ReflectionTestUtils.setField(config, "bootstrapServers", "localhost:9092");

        ProducerFactory<String, Object> pf = config.producerFactory();
        Map<String, Object> props = ((DefaultKafkaProducerFactory<String, Object>) pf).getConfigurationProperties();

        assertEquals("localhost:9092", props.get(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG));
        assertEquals(StringSerializer.class, props.get(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG));
        assertEquals(StringSerializer.class, props.get(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG));
        assertEquals("all", props.get(ProducerConfig.ACKS_CONFIG));
        assertEquals(true, props.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG));
        assertEquals("PLAINTEXT", props.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
        assertEquals(2000, props.get(ProducerConfig.MAX_BLOCK_MS_CONFIG));
        assertEquals(3, props.get(ProducerConfig.RETRIES_CONFIG));
        assertFalse(props.containsKey("ssl.truststore.location"));
    }

    private List<ConsumerRecord<String, String>> pollForKey(String topic, String groupId, String expectedKey) {
        List<ConsumerRecord<String, String>> matched = new ArrayList<>();
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, embeddedKafkaBroker.getBrokersAsString());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(Collections.singletonList(topic));
            long deadline = System.currentTimeMillis() + 10000L;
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
    static class TestConfig {

        @Bean
        public ObjectMapper objectMapper() {
            return new ObjectMapper().registerModule(new JavaTimeModule());
        }
    }
}
