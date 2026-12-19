package com.carepay.demo.security;

import org.springframework.boot.autoconfigure.service.connection.ConnectionDetails;

/** Where SpiceDB listens; supplied by Docker Compose when it runs the stack, else {@code spicedb.host}. */
public interface SpiceDBConnectionDetails extends ConnectionDetails {
    /** gRPC target, {@code host:port} */
    String getTarget();
}
