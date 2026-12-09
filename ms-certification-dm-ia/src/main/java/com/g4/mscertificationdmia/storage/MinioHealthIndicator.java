package com.g4.mscertificationdmia.storage;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/** Shows up as the "minio" component and is part of the readiness group. */
@Component("minio")
class MinioHealthIndicator implements HealthIndicator {

    private final StorageService storage;

    MinioHealthIndicator(StorageService storage) {
        this.storage = storage;
    }

    @Override
    public Health health() {
        try {
            storage.ensureBuckets();      // also heals a missing bucket
            return Health.up().build();
        } catch (Exception e) {
            return Health.down().withDetail("error", "object storage unreachable").build();
        }
    }
}
