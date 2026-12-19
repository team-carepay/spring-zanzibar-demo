package com.carepay.demo.security;

import org.springframework.boot.docker.compose.core.RunningService;
import org.springframework.boot.docker.compose.service.connection.DockerComposeConnectionDetailsFactory;
import org.springframework.boot.docker.compose.service.connection.DockerComposeConnectionSource;

/**
 * {@link SpiceDBConnectionDetails} for the spicedb service of compose.yml, on its random host port. Registered in
 * META-INF/spring.factories; spring-boot-docker-compose is development only, so without it this factory is skipped.
 */
class SpiceDBDockerComposeConnectionDetailsFactory extends DockerComposeConnectionDetailsFactory<SpiceDBConnectionDetails> {

    private static final int GRPC_PORT = 50051;

    SpiceDBDockerComposeConnectionDetailsFactory() {
        // The image name including its namespace, without registry or tag
        super("authzed/spicedb");
    }

    @Override
    protected SpiceDBConnectionDetails getDockerComposeConnectionDetails(final DockerComposeConnectionSource source) {
        final RunningService service = source.getRunningService();
        // migrate runs the same image without publishing a port; only the server itself is a connection
        return service.ports().getAll().isEmpty() ? null : new SpiceDBDockerComposeConnectionDetails(service);
    }

    private static final class SpiceDBDockerComposeConnectionDetails extends DockerComposeConnectionDetails implements SpiceDBConnectionDetails {

        private final String target;

        SpiceDBDockerComposeConnectionDetails(final RunningService service) {
            super(service);
            target = service.host() + ":" + service.ports().getTcp(GRPC_PORT);
        }

        @Override
        public String getTarget() {
            return target;
        }
    }
}
