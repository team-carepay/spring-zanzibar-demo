package com.carepay.demo.configuration;

import java.util.List;

import org.springframework.boot.docker.compose.core.RunningService;
import org.springframework.boot.docker.compose.service.connection.DockerComposeConnectionDetailsFactory;
import org.springframework.boot.docker.compose.service.connection.DockerComposeConnectionSource;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;

/**
 * {@link KafkaConnectionDetails} for the kafka service of compose.yml: Spring Boot has no Docker Compose support for
 * Kafka. Registered in META-INF/spring.factories; spring-boot-docker-compose is development only, so without it this
 * factory is skipped.
 */
class KafkaDockerComposeConnectionDetailsFactory extends DockerComposeConnectionDetailsFactory<KafkaConnectionDetails> {

    /** The EXTERNAL listener; the broker advertises it as localhost:KAFKA_PORT, so its host port is KAFKA_PORT too. */
    private static final int EXTERNAL_PORT = 9094;

    KafkaDockerComposeConnectionDetailsFactory() {
        super("quay.io/ogunalp/kafka-native");
    }

    @Override
    protected KafkaConnectionDetails getDockerComposeConnectionDetails(final DockerComposeConnectionSource source) {
        return new KafkaDockerComposeConnectionDetails(source.getRunningService());
    }

    private static final class KafkaDockerComposeConnectionDetails extends DockerComposeConnectionDetails implements KafkaConnectionDetails {

        private final List<String> bootstrapServers;

        KafkaDockerComposeConnectionDetails(final RunningService service) {
            super(service);
            bootstrapServers = List.of(service.host() + ":" + service.ports().getTcp(EXTERNAL_PORT));
        }

        @Override
        public List<String> getBootstrapServers() {
            return bootstrapServers;
        }
    }
}
