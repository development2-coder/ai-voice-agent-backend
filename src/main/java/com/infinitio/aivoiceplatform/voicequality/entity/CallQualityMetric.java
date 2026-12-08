package com.infinitio.aivoiceplatform.voicequality.entity;

import com.infinitio.aivoiceplatform.common.entity.BaseEntity;

import jakarta.persistence.*;

import lombok.*;

import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

@Entity
@Table(
        name = "call_quality_metrics",
        indexes = {

                @Index(
                        name = "idx_quality_tenant",
                        columnList = "tenant_id"
                ),

                @Index(
                        name = "idx_quality_created",
                        columnList = "created_at"
                ),

                @Index(
                        name = "idx_quality_agent",
                        columnList = "agent_id"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class CallQualityMetric extends BaseEntity {

    @Column(
            name = "call_public_id",
            nullable = false,
            unique = true,
            length = 100
    )
    private String callPublicId;

    @Column(
            name = "tenant_id",
            nullable = false,
            length = 100
    )
    private String tenantId;

    @Column(name = "agent_id", length = 100)
    private String agentId;

    @Column(name = "flow_public_id", length = 100)
    private String flowPublicId;

    @Column(name = "language", length = 50)
    private String language;

    @Column(name = "stt_provider", length = 50)
    private String sttProvider;

    @Column(name = "llm_provider", length = 50)
    private String llmProvider;

    @Column(name = "tts_provider", length = 50)
    private String ttsProvider;

    @Builder.Default
    @Column(name = "stt_latency_ms")
    private Long sttLatencyMs = 0L;

    @Builder.Default
    @Column(name = "llm_latency_ms")
    private Long llmLatencyMs = 0L;

    @Builder.Default
    @Column(name = "tts_latency_ms")
    private Long ttsLatencyMs = 0L;

    @Builder.Default
    @Column(name = "first_transcript_latency_ms")
    private Long firstTranscriptLatencyMs = 0L;

    @Builder.Default
    @Column(name = "first_audio_latency_ms")
    private Long firstAudioLatencyMs = 0L;

    @Builder.Default
    @Column(name = "total_duration_ms")
    private Long totalDurationMs = 0L;

    @Builder.Default
    @Column(name = "total_turns")
    private Integer totalTurns = 0;

    @Builder.Default
    @Column(name = "interruption_count")
    private Integer interruptionCount = 0;

    @Builder.Default
    @Column(name = "error_count")
    private Integer errorCount = 0;

    @Builder.Default
    @Column(name = "transfer_count")
    private Integer transferCount = 0;

    @Column(name = "completion_status", length = 30)
    private String completionStatus;

    @Column(name = "quality_score", precision = 5, scale = 2)
    private BigDecimal qualityScore;
}