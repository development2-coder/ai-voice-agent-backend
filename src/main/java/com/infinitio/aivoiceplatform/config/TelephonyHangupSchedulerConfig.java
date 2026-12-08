package com.infinitio.aivoiceplatform.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

@Configuration
public class TelephonyHangupSchedulerConfig {

    @Bean(destroyMethod = "shutdown")
    public ScheduledExecutorService telephonyHangupScheduler() {

        return Executors.newScheduledThreadPool(2);
    }
}