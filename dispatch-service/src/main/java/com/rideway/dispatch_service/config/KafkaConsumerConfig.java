package com.rideway.dispatch_service.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableKafka
@Slf4j
public class KafkaConsumerConfig {

    @Bean
    public CommonErrorHandler kafkaErrorHandler(ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider) {
        KafkaTemplate<String, Object> template = kafkaTemplateProvider.getIfAvailable();
        DefaultErrorHandler errorHandler;
        if (template != null) {
            DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                    template,
                    (record, ex) -> {
                        log.error("Routing failed Kafka record on topic {} to DLT: {}", record.topic(), ex.getMessage());
                        return new TopicPartition(record.topic() + ".DLT", record.partition());
                    }
            );
            errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(2000L, 2L));
        } else {
            errorHandler = new DefaultErrorHandler(new FixedBackOff(2000L, 2L));
        }
        errorHandler.addNotRetryableExceptions(IllegalArgumentException.class);
        return errorHandler;
    }
}
