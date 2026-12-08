package com.infinitio.aivoiceplatform.telephony.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(
        name = "transfer_assignment_cursors",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_transfer_cursor_tenant_department",
                columnNames = {"tenant_public_id", "department"}
        )
)
@Getter
@Setter
public class TransferAssignmentCursor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_public_id", nullable = false)
    private String tenantPublicId;

    @Column(name = "department", nullable = false)
    private String department;

    @Column(name = "last_user_id")
    private Long lastUserId;
}