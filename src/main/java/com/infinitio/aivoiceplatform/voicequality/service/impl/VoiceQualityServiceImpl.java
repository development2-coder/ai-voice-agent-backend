package com.infinitio.aivoiceplatform.voicequality.service.impl;

import com.infinitio.aivoiceplatform.voicequality.dto.response.*;

import com.infinitio.aivoiceplatform.voicequality.entity.CallQualityMetric;

import com.infinitio.aivoiceplatform.voicequality.repository.CallQualityMetricRepository;

import com.infinitio.aivoiceplatform.voicequality.service.VoiceQualityService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.LocalDate;
import java.time.LocalDateTime;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VoiceQualityServiceImpl
        implements VoiceQualityService {

    private final CallQualityMetricRepository repository;

    private static final Integer NOT_DELETED = 0;


    @Override
    public VoiceQualityOverviewResponse getOverview(
            String tenantId,
            LocalDate from,
            LocalDate to) {

        List<CallQualityMetric> records =
                getRecords(tenantId, from, to);

        long total = records.size();

        long completed = countStatus(records, "COMPLETED");

        long failed = countStatus(records, "FAILED");

        long transferred = countStatus(records, "TRANSFERRED");

        return VoiceQualityOverviewResponse.builder()

                .totalCalls(total)

                .completedCalls(completed)

                .failedCalls(failed)

                .transferredCalls(transferred)

                .averageQualityScore(
                        averageDecimal(records,
                                CallQualityMetric::getQualityScore)
                )

                .averageSttLatencyMs(
                        averageLong(records,
                                CallQualityMetric::getSttLatencyMs)
                )

                .averageLlmLatencyMs(
                        averageLong(records,
                                CallQualityMetric::getLlmLatencyMs)
                )

                .averageTtsLatencyMs(
                        averageLong(records,
                                CallQualityMetric::getTtsLatencyMs)
                )

                .averageFirstAudioLatencyMs(
                        averageLong(records,
                                CallQualityMetric::getFirstAudioLatencyMs)
                )

                .totalInterruptions(
                        sum(records,
                                CallQualityMetric::getInterruptionCount)
                )

                .totalErrors(
                        sum(records,
                                CallQualityMetric::getErrorCount)
                )

                .build();
    }

    @Override
    public List<VoiceQualityTrendResponse> getTrends(
            String tenantId,
            int days) {

        if (days < 1 || days > 90) {
            throw new IllegalArgumentException(
                    "Days must be between 1 and 90."
            );
        }

        LocalDate today = LocalDate.now(
                java.time.ZoneId.of("Asia/Kolkata")
        );

        LocalDate from = today.minusDays(days - 1);

        List<CallQualityMetric> records =
                getRecords(tenantId, from, today);

        Map<LocalDate, List<CallQualityMetric>> grouped =
                records.stream().collect(
                        Collectors.groupingBy(
                                record -> record.getCreatedAt().toLocalDate()
                        )
                );

        List<VoiceQualityTrendResponse> result =
                new ArrayList<>();

        for (int i = 0; i < days; i++) {

            LocalDate date = from.plusDays(i);

            List<CallQualityMetric> daily =
                    grouped.getOrDefault(date, Collections.emptyList());

            result.add(
                    VoiceQualityTrendResponse.builder()

                            .date(date)

                            .totalCalls((long) daily.size())

                            .averageQualityScore(
                                    averageDecimal(daily,
                                            CallQualityMetric::getQualityScore)
                            )

                            .averageLatencyMs(
                                    averageOverallLatency(daily)
                            )

                            .failedCalls(
                                    countStatus(daily, "FAILED")
                            )

                            .build()
            );
        }

        return result;
    }

    @Override
    public ProviderQualityResponse getProviderQuality(
            String tenantId,
            LocalDate from,
            LocalDate to) {

        List<CallQualityMetric> records =
                getRecords(tenantId, from, to);

        return ProviderQualityResponse.builder()

                .stt(buildProviderMetrics(
                        records,
                        CallQualityMetric::getSttProvider,
                        CallQualityMetric::getSttLatencyMs
                ))

                .llm(buildProviderMetrics(
                        records,
                        CallQualityMetric::getLlmProvider,
                        CallQualityMetric::getLlmLatencyMs
                ))

                .tts(buildProviderMetrics(
                        records,
                        CallQualityMetric::getTtsProvider,
                        CallQualityMetric::getTtsLatencyMs
                ))

                .build();
    }



    private List<CallQualityMetric> getRecords(
            String tenantId,
            LocalDate from,
            LocalDate to) {

        LocalDate today = LocalDate.now(
                java.time.ZoneId.of("Asia/Kolkata")
        );

        LocalDate resolvedTo =
                to != null ? to : today;

        LocalDate resolvedFrom =
                from != null ? from : resolvedTo.minusDays(6);

        if (resolvedFrom.isAfter(resolvedTo)) {

            throw new IllegalArgumentException(
                    "'from' date cannot be after 'to' date."
            );
        }

        LocalDateTime startDateTime =
                resolvedFrom.atStartOfDay();

        LocalDateTime endDateTime =
                resolvedTo.plusDays(1).atStartOfDay()
                        .minusNanos(1);

        if (tenantId == null) {

            return repository.findByCreatedAtBetweenAndIsDeleted(
                    startDateTime,
                    endDateTime,
                    NOT_DELETED
            );
        }

        return repository
                .findByTenantIdAndCreatedAtBetweenAndIsDeleted(
                        tenantId,
                        startDateTime,
                        endDateTime,
                        NOT_DELETED
                );
    }



    private long countStatus(
            List<CallQualityMetric> records,
            String status) {

        return records.stream()
                .filter(record -> status.equalsIgnoreCase(
                        record.getCompletionStatus()
                ))
                .count();
    }

    private long sum(
            List<CallQualityMetric> records,
            Function<CallQualityMetric, Integer> extractor) {

        return records.stream()
                .map(extractor)
                .filter(Objects::nonNull)
                .mapToLong(Integer::longValue)
                .sum();
    }

    private long averageLong(
            List<CallQualityMetric> records,
            Function<CallQualityMetric, Long> extractor) {

        return Math.round(
                records.stream()
                        .map(extractor)
                        .filter(Objects::nonNull)
                        .mapToLong(Long::longValue)
                        .average()
                        .orElse(0)
        );
    }

    private BigDecimal averageDecimal(
            List<CallQualityMetric> records,
            Function<CallQualityMetric, BigDecimal> extractor) {

        return records.stream()
                .map(extractor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(
                        BigDecimal.valueOf(
                                records.stream()
                                        .map(extractor)
                                        .filter(Objects::nonNull)
                                        .count() == 0
                                        ? 1
                                        : records.stream()
                                        .map(extractor)
                                        .filter(Objects::nonNull)
                                        .count()
                        ),
                        2,
                        RoundingMode.HALF_UP
                );
    }

    private long averageOverallLatency(
            List<CallQualityMetric> records) {

        return Math.round(
                records.stream()
                        .mapToLong(record ->
                                record.getSttLatencyMs()
                                        + record.getLlmLatencyMs()
                                        + record.getTtsLatencyMs()
                        )
                        .average()
                        .orElse(0)
        );
    }

    private List<ProviderQualityResponse.ProviderMetric>
    buildProviderMetrics(
            List<CallQualityMetric> records,
            Function<CallQualityMetric, String> providerExtractor,
            Function<CallQualityMetric, Long> latencyExtractor) {

        Map<String, List<CallQualityMetric>> grouped =
                records.stream()
                        .filter(record ->
                                providerExtractor.apply(record) != null
                        )
                        .collect(Collectors.groupingBy(
                                providerExtractor
                        ));

        return grouped.entrySet()
                .stream()
                .map(entry -> {

                    List<CallQualityMetric> providerRecords =
                            entry.getValue();

                    long errors = providerRecords.stream()
                            .mapToLong(record ->
                                    record.getErrorCount() == null
                                            ? 0
                                            : record.getErrorCount()
                            )
                            .sum();

                    return ProviderQualityResponse.ProviderMetric
                            .builder()

                            .provider(entry.getKey())

                            .totalCalls(
                                    (long) providerRecords.size()
                            )

                            .averageLatencyMs(
                                    averageLong(
                                            providerRecords,
                                            latencyExtractor
                                    )
                            )

                            .errorCount(errors)

                            .build();
                })
                .toList();
    }
}