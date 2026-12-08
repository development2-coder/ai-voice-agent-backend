
package com.infinitio.aivoiceplatform.voicequality.service;

import com.infinitio.aivoiceplatform.callsession.entity.CallSession;
import com.infinitio.aivoiceplatform.callsession.repository.CallSessionRepository;
import com.infinitio.aivoiceplatform.voicequality.entity.CallQualityMetric;
import com.infinitio.aivoiceplatform.voicequality.repository.CallQualityMetricRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.function.Consumer;

import static com.infinitio.aivoiceplatform.common.constants.ApplicationConstants.NOT_DELETED;

@Service
@RequiredArgsConstructor
@Slf4j
public class VoiceQualityCallRecorder {

    private final CallQualityMetricRepository metricRepository;

    private final CallSessionRepository callSessionRepository;

    /**
     * Creates one quality record for a call.
     *
     * @return true only when a new record is created
     */
    @Transactional
    public boolean startCall(String callId) {

        if (metricRepository
                .findByCallPublicIdAndIsDeleted(callId, NOT_DELETED)
                .isPresent()) {

            return false;
        }

        CallSession session = callSessionRepository
                .findByCallIdAndIsDeleted(callId, NOT_DELETED)
                .orElseThrow(() -> new IllegalStateException(
                        "Call session not found: " + callId
                ));

        CallQualityMetric metric = CallQualityMetric.builder()

                .callPublicId(callId)

                .tenantId(session.getTenantId())

                .agentId(session.getAgentId())

                .flowPublicId(session.getFlowPublicId())

                .language(session.getLanguage())

                .completionStatus("IN_PROGRESS")

                .sttLatencyMs(0L)
                .llmLatencyMs(0L)
                .ttsLatencyMs(0L)

                .firstTranscriptLatencyMs(0L)
                .firstAudioLatencyMs(0L)

                .totalDurationMs(0L)

                .totalTurns(0)

                .interruptionCount(0)
                .errorCount(0)
                .transferCount(0)

                .createdBy(session.getCreatedBy())

                .build();

        metricRepository.save(metric);

        log.info(
                "Voice quality record created. callId={}, tenantId={}, agentId={}",
                callId,
                session.getTenantId(),
                session.getAgentId()
        );

        return true;
    }

    @Transactional
    public void recordSttLatency(
            String callId,
            String provider,
            long latencyMs) {

        update(callId, metric -> {

            metric.setSttProvider(provider);

            metric.setSttLatencyMs(
                    value(metric.getSttLatencyMs()) + latencyMs
            );
        });
    }

    @Transactional
    public void recordLlmLatency(
            String callId,
            String provider,
            long latencyMs) {

        update(callId, metric -> {

            metric.setLlmProvider(provider);

            metric.setLlmLatencyMs(
                    value(metric.getLlmLatencyMs()) + latencyMs
            );

            metric.setTotalTurns(
                    value(metric.getTotalTurns()) + 1
            );
        });
    }

    @Transactional
    public void recordTtsLatency(
            String callId,
            String provider,
            long latencyMs) {

        update(callId, metric -> {

            metric.setTtsProvider(provider);

            metric.setTtsLatencyMs(
                    value(metric.getTtsLatencyMs()) + latencyMs
            );
        });
    }

    @Transactional
    public void recordFirstTranscriptLatency(
            String callId,
            long latencyMs) {

        update(callId, metric -> {

            if (value(metric.getFirstTranscriptLatencyMs()) == 0L) {
                metric.setFirstTranscriptLatencyMs(latencyMs);
            }
        });
    }

    @Transactional
    public void recordFirstAudioLatency(
            String callId,
            long latencyMs) {

        update(callId, metric -> {

            if (value(metric.getFirstAudioLatencyMs()) == 0L) {
                metric.setFirstAudioLatencyMs(latencyMs);
            }
        });
    }

    @Transactional
    public void recordInterruption(String callId) {

        update(callId, metric ->

                metric.setInterruptionCount(
                        value(metric.getInterruptionCount()) + 1
                )
        );
    }

    @Transactional
    public void recordError(String callId) {

        update(callId, metric ->

                metric.setErrorCount(
                        value(metric.getErrorCount()) + 1
                )
        );
    }

    /**
     * Finishes a call only once.
     *
     * Allowed statuses:
     * COMPLETED, FAILED, TRANSFERRED
     */
    @Transactional
    public boolean finishCall(
            String callId,
            String status) {

        CallQualityMetric metric = metricRepository
                .findForUpdate(callId, NOT_DELETED)
                .orElse(null);

        if (metric == null) {

            log.warn(
                    "Quality record not found while finishing call. callId={}",
                    callId
            );

            return false;
        }

        if (!"IN_PROGRESS".equalsIgnoreCase(
                metric.getCompletionStatus()
        )) {

            return false;
        }

        LocalDateTime startedAt = metric.getCreatedAt();

        if (startedAt != null) {

            long durationMs = Duration.between(
                    startedAt,
                    LocalDateTime.now()
            ).toMillis();

            metric.setTotalDurationMs(
                    Math.max(0L, durationMs)
            );
        }

        metric.setCompletionStatus(status);

        if ("TRANSFERRED".equalsIgnoreCase(status)) {
            metric.setTransferCount(1);
        }

        metricRepository.save(metric);

        log.info(
                "Voice quality record completed. callId={}, status={}, durationMs={}",
                callId,
                status,
                metric.getTotalDurationMs()
        );

        return true;
    }

    /**
     * Updates the existing call record.
     * Uses a database lock to prevent concurrent updates
     * from overwriting one another.
     */
    private void update(
            String callId,
            Consumer<CallQualityMetric> updater) {

        CallQualityMetric metric = metricRepository
                .findForUpdate(callId, NOT_DELETED)
                .orElse(null);

        if (metric == null) {

            log.warn(
                    "Cannot record voice quality event; call record missing. callId={}",
                    callId
            );

            return;
        }

        if (!"IN_PROGRESS".equalsIgnoreCase(
                metric.getCompletionStatus()
        )) {

            return;
        }

        updater.accept(metric);

        metricRepository.save(metric);
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }

    private int value(Integer value) {
        return value == null ? 0 : value;
    }

    @Transactional
    public void recordSttProvider(
            String callId,
            String provider) {

        update(callId, metric ->
                metric.setSttProvider(provider)
        );
    }

}
