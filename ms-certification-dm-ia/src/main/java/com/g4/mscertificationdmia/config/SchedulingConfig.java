package com.g4.mscertificationdmia.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Background jobs (spec 9.6): re-certification, complement expiry, delivery of decisions to S3.
 * One instance runs in the demo. If the service is ever scaled out, add ShedLock to the jobs.
 * Tests switch scheduling off (s2.scheduling.enabled=false) and call the jobs directly.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "s2.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
