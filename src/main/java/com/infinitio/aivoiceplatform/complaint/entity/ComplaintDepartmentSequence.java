package com.infinitio.aivoiceplatform.complaint.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
        name = "complaint_department_sequences",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_complaint_department_sequence",
                columnNames = {"tenant_id", "department_key", "sequence_year"}
        )
)
public class ComplaintDepartmentSequence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "department_key", nullable = false, length = 150)
    private String departmentKey;

    @Column(name = "sequence_year", nullable = false)
    private Integer sequenceYear;

    @Column(name = "last_number", nullable = false)
    private Long lastNumber = 0L;

    @Column(name = "last_assigned_user_id")
    private Long lastAssignedUserId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        if (createdAt == null) {
            createdAt = now;
        }

        if (updatedAt == null) {
            updatedAt = now;
        }

        if (lastNumber == null) {
            lastNumber = 0L;
        }
    }

    @PreUpdate
    public void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
