package com.infinitio.aivoiceplatform.voicequality.service;

import io.micrometer.core.instrument.MeterRegistry;

import io.micrometer.core.instrument.Timer;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class VoiceQualityMetricsService {

    private final MeterRegistry meterRegistry;

    public void recordLatency(
            String component,
            String provider,
            long latencyMs) {

        if (latencyMs < 0) {
            return;
        }

        Timer.builder("voice.component.latency")
                .description("AI voice component processing latency")
                .tag("component", component)
                .tag("provider", normalize(provider))
                .register(meterRegistry)
                .record(latencyMs, TimeUnit.MILLISECONDS);
    }

    public void recordCallStarted() {

        meterRegistry.counter(
                "voice.calls",
                "status", "started"
        ).increment();
    }

    public void recordCallCompleted() {

        meterRegistry.counter(
                "voice.calls",
                "status", "completed"
        ).increment();
    }

    public void recordCallFailed() {

        meterRegistry.counter(
                "voice.calls",
                "status", "failed"
        ).increment();
    }

    public void recordCallTransferred() {

        meterRegistry.counter(
                "voice.calls",
                "status", "transferred"
        ).increment();
    }

    public void recordInterruption() {

        meterRegistry.counter(
                "voice.interruptions"
        ).increment();
    }

    public void recordProviderError(
            String component,
            String provider) {

        meterRegistry.counter(
                "voice.provider.errors",
                "component", component,
                "provider", normalize(provider)
        ).increment();
    }

    public void recordFirstAudioLatency(
            String provider,
            long latencyMs) {

        recordLatency(
                "first_audio",
                provider,
                latencyMs
        );
    }

    private String normalize(String provider) {

        if (provider == null || provider.isBlank()) {
            return "unknown";
        }

        return provider.trim().toLowerCase();
    }
}