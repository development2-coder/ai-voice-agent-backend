
package com.infinitio.aivoiceplatform.notification.service;

import com.infinitio.aivoiceplatform.notification.dto.EmailRequest;

/**
 * Centralized Email Service.
 *
 * Provides reusable email functionality
 * across all platform modules.
 */
public interface EmailService {

    /**
     * Sends a generic email.
     */
    void sendEmail(EmailRequest request);

    /**
     * Sends a password reset email.
     */
    void sendPasswordResetEmail(
            String toEmail,
            String resetUrl
    );
}
