package com.logistics.backend.global.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// @Scheduled 작업(매일 수요 예측)을 켠다. app.forecast.scheduler.enabled=true 일 때만
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.forecast.scheduler.enabled", havingValue = "true")
public class SchedulingConfig {
}
