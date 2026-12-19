package com.carepay.demo.security.keys;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Runs {@link EncryptionMaintenance} at startup (before {@code ApplicationReadyEvent}, so seeding code sees migrated
 * data) when {@code encryption.maintenance.enabled} is true.
 */
@Component
@RequiredArgsConstructor
public class EncryptionMaintenanceRunner implements ApplicationRunner {
    private final EncryptionMaintenance maintenance;
    private final EncryptionProperties properties;

    @Override
    public void run(final ApplicationArguments args) {
        if (properties.maintenance().enabled()) {
            maintenance.run();
        }
    }
}
