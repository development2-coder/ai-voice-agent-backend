package com.infinitio.aivoiceplatform.complaint.entity;

import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.common.entity.BaseEntity;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintPriority;
import com.infinitio.aivoiceplatform.complaint.constant.ComplaintStatus;
import com.infinitio.aivoiceplatform.organization.tenant.entity.Tenant;
import com.infinitio.aivoiceplatform.user.entity.User;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "complaints",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_complaint_number",
                        columnNames = "complaint_number"
                )
        },
        indexes = {
                @Index(
                        name = "idx_complaint_tenant_department",
                        columnList = "tenant_id, department"
                ),
                @Index(
                        name = "idx_complaint_assigned_user",
                        columnList = "assigned_user_id"
                ),
                @Index(
                        name = "idx_complaint_status",
                        columnList = "status"
                ),
                @Index(
                        name = "idx_complaint_call",
                        columnList = "call_id"
                )
        }
)
public class Complaint extends BaseEntity {

    @Column(
            name = "complaint_number",
            nullable = false,
            unique = true,
            length = 255
    )
    private String complaintNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tenant_id",
            nullable = false
    )
    private Tenant tenant;

    @Column(name = "department", nullable = false, length = 150)
    private String department;

    @Column(name = "customer_name", length = 200)
    private String customerName;

    @Column(name = "customer_mobile", length = 20)
    private String customerMobile;

    @Column(name = "subject", nullable = false, length = 300)
    private String subject;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "conversation_summary", columnDefinition = "TEXT")
    private String conversationSummary;

    /**
     * Complete User Input card values collected during the flow.
     * Example: accountNumber, customerName, issueCategory, etc.
     */
    @Column(name = "customer_inputs", columnDefinition = "JSON")
    private String customerInputs;

    /**
     * Full AI/customer conversation transcript snapshot.
     */
    @Column(name = "transcript", columnDefinition = "JSON")
    private String transcript;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "call_id")
    private Call call;

    /**
     * CallSession is linked by its public ID.
     * Existing CallSession.callId is a String.
     */
    @Column(name = "call_session_public_id", length = 100)
    private String callSessionPublicId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_user_id")
    private User assignedSupervisor;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ComplaintStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 20)
    private ComplaintPriority priority;

    @Column(name = "assigned_at")
    private LocalDateTime assignedAt;

    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;
}