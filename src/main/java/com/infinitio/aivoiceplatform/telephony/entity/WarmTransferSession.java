
package com.infinitio.aivoiceplatform.telephony.entity;

import com.infinitio.aivoiceplatform.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "telephony_warm_transfer_sessions",
        indexes = {
                @Index(
                        name = "idx_warm_transfer_provider_call",
                        columnList = "provider_call_id"
                ),
                @Index(
                        name = "idx_warm_transfer_status",
                        columnList = "transfer_status"
                )
        }
)
public class WarmTransferSession extends BaseEntity {

    @Column(
            name = "provider_call_id",
            nullable = false,
            unique = true,
            length = 150
    )
    private String providerCallId;

    @Column(name = "bridge_sid", length = 150)
    private String bridgeSid;

    @Column(name = "customer_leg_sid", length = 150)
    private String customerLegSid;

    @Column(name = "supervisor_leg_sid", length = 150)
    private String supervisorLegSid;

    @Column(name = "ai_leg_sid", length = 150)
    private String aiLegSid;

    @Column(
            name = "transfer_status",
            nullable = false,
            length = 40
    )
    private String transferStatus;

    @Column(name = "announcement_status", length = 40)
    private String announcementStatus;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;
}
