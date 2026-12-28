package com.ssafy.kkugi.global.event;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.MicrometerConsumerListener;
import org.springframework.kafka.core.MicrometerProducerListener;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 내구 이벤트를 Kafka로 전달하는 설정이다(ADR-0036). {@code kkugi.event.kafka.enabled}가 true인 서버에서만 켜진다. 브로커가 꺼져
 * 있어도 서버는 뜬다. 토픽은 처음 보낼 때와 전송이 실패한 뒤에 확인하고 없으면 만든다.
 */
@Configuration
@ConditionalOnProperty(name = KafkaEventConfig.ENABLED_PROPERTY, havingValue = "true")
class KafkaEventConfig {

    static final String ENABLED_PROPERTY = "kkugi.event.kafka.enabled";
    static final int PARTITIONS = 3;

    private static final int ADMIN_TIMEOUT_SECONDS = 3;

    private final String bootstrapServers;
    private final short replicas;

    KafkaEventConfig(
            @Value("${kkugi.event.kafka.bootstrap-servers}") String bootstrapServers,
            @Value("${kkugi.event.kafka.replicas:1}") short replicas) {
        this.bootstrapServers = bootstrapServers;
        this.replicas = replicas;
    }

    @Bean
    DefaultKafkaProducerFactory<String, String> eventProducerFactory(MeterRegistry meters) {
        Map<String, Object> config = new HashMap<>();
        config.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        // 기본값은 60초와 120초다. 브로커가 멈춘 것을 빨리 알고 다시 보내게 줄인다
        config.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 1_000);
        config.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 2_000);
        config.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 3_000);
        var factory = new DefaultKafkaProducerFactory<String, String>(config);
        factory.addListener(new MicrometerProducerListener<>(meters));
        return factory;
    }

    @Bean
    DefaultKafkaConsumerFactory<String, String> eventConsumerFactory(MeterRegistry meters) {
        Map<String, Object> config = new HashMap<>();
        config.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        // 새 핸들러의 group은 토픽에 남은 이벤트부터 읽는다. latest이면 group이 생기기 전의 이벤트를 건너뛴다
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        config.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false);
        config.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 50);
        // 꺼진 서버가 맡던 파티션을 남은 서버가 넘겨받기까지의 시간이다. 기본값은 45초다
        config.put(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, 10_000);
        config.put(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG, 3_000);
        // 소비자가 뜬 뒤 만들어진 토픽을 찾는 주기다. 기본값은 5분이다
        config.put(CommonClientConfigs.METADATA_MAX_AGE_CONFIG, 10_000);
        var factory = new DefaultKafkaConsumerFactory<String, String>(config);
        factory.addListener(new MicrometerConsumerListener<>(meters));
        return factory;
    }

    @Bean
    KafkaAdmin eventKafkaAdmin() {
        KafkaAdmin admin =
                new KafkaAdmin(
                        Map.of(
                                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                                bootstrapServers,
                                AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG,
                                2_000,
                                AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG,
                                ADMIN_TIMEOUT_SECONDS * 1_000));
        // 서버 시작이 브로커를 기다리지 않게 처음 보낼 때 만든다
        admin.setAutoCreate(false);
        admin.setOperationTimeout(ADMIN_TIMEOUT_SECONDS);
        return admin;
    }

    @Bean
    KafkaOutboxPublisher kafkaOutboxPublisher(
            DurableEventHandlerRegistry registry,
            EventPublicationRepository repository,
            EventPublicationTime time,
            PlatformTransactionManager transactionManager,
            DefaultKafkaProducerFactory<String, String> producers,
            KafkaAdmin admin,
            MeterRegistry meters) {
        return new KafkaOutboxPublisher(
                registry,
                repository,
                time,
                transactionManager,
                new KafkaTemplate<>(producers),
                () ->
                        admin.createOrModifyTopics(
                                registry.routes().stream()
                                        .map(this::topic)
                                        .toArray(NewTopic[]::new)),
                meters);
    }

    private NewTopic topic(EventRoute route) {
        return TopicBuilder.name(route.topic()).partitions(PARTITIONS).replicas(replicas).build();
    }

    @Bean
    KafkaEventConsumers kafkaEventConsumers(
            DurableEventHandlerRegistry registry,
            DefaultKafkaConsumerFactory<String, String> consumers,
            EventPublicationDelivery delivery) {
        return new KafkaEventConsumers(registry, consumers, delivery);
    }
}
