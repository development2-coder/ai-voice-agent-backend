
package com.infinitio.aivoiceplatform.telephony.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupervisorTransferAnnouncementDto {

    private String complaintNumber;

    private String department;

    private String customerName;

    private String customerMobile;

    private String subject;

    private String complaintSummary;

    private String supervisorName;

    /**
     * Text to be played privately to the supervisor
     * before connecting the customer.
     */
    private String announcementText;
}
