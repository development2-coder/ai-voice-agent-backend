
package com.infinitio.aivoiceplatform.notification.service.impl;

import com.infinitio.aivoiceplatform.notification.dto.EmailRequest;
import com.infinitio.aivoiceplatform.notification.service.EmailService;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String fromEmail;

    @Value("${app.mail.from-name}")
    private String fromName;


    // =========================================================
    // SEND GENERIC EMAIL
    // =========================================================

    @Override
    public void sendEmail(EmailRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "Email request is required."
            );
        }

        if (request.getTo() == null
                || request.getTo().isEmpty()) {

            throw new IllegalArgumentException(
                    "Recipient email is required."
            );
        }

        if (request.getSubject() == null
                || request.getSubject().isBlank()) {

            throw new IllegalArgumentException(
                    "Email subject is required."
            );
        }

        if (request.getBody() == null) {

            throw new IllegalArgumentException(
                    "Email body is required."
            );
        }

        try {

            MimeMessage message =
                    mailSender.createMimeMessage();

            MimeMessageHelper helper =
                    new MimeMessageHelper(
                            message,
                            true,
                            "UTF-8"
                    );

            // Sender
            helper.setFrom(
                    fromEmail,
                    fromName
            );

            // To
            helper.setTo(
                    request.getTo().toArray(new String[0])
            );

            // CC
            if (request.getCc() != null
                    && !request.getCc().isEmpty()) {

                helper.setCc(
                        request.getCc().toArray(new String[0])
                );
            }

            // BCC
            if (request.getBcc() != null
                    && !request.getBcc().isEmpty()) {

                helper.setBcc(
                        request.getBcc().toArray(new String[0])
                );
            }

            // Subject
            helper.setSubject(
                    request.getSubject()
            );

            // Body
            helper.setText(
                    request.getBody(),
                    request.isHtml()
            );

            // Send
            mailSender.send(message);

            log.info(
                    "Email sent successfully. recipientCount={}",
                    request.getTo().size()
            );

        } catch (
                MessagingException
                | UnsupportedEncodingException exception
        ) {

            log.error(
                    "Email sending failed.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to send email.",
                    exception
            );
        }
    }


    // =========================================================
    // SEND PASSWORD RESET EMAIL
    // =========================================================

    @Override
    public void sendPasswordResetEmail(
            String toEmail,
            String resetUrl
    ) {

        if (toEmail == null || toEmail.isBlank()
                || resetUrl == null || resetUrl.isBlank()) {

            throw new IllegalArgumentException(
                    "Recipient email and reset URL are required."
            );
        }

        String html = """
                <!DOCTYPE html>
                <html>
                <body style="font-family:Arial,sans-serif;
                             background:#f5f5fb;padding:30px;">

                    <div style="max-width:550px;
                                margin:auto;
                                background:white;
                                padding:35px;
                                border-radius:12px;">

                        <h2 style="color:#39318e;">
                            Reset Your Password
                        </h2>

                        <p>Hello,</p>

                        <p>
                            We received a request to reset
                            your Infinitalk account password.
                        </p>

                        <p>
                            Click the button below to create
                            your new password.
                        </p>

                        <div style="text-align:center;
                                    margin:30px 0;">

                            <a href="%s"
                               style="background:#4335b5;
                                      color:white;
                                      padding:14px 30px;
                                      text-decoration:none;
                                      border-radius:8px;
                                      display:inline-block;">
                                Reset Password
                            </a>

                        </div>

                        <p>
                            This link expires in 15 minutes
                            or the configured token lifetime.
                        </p>

                        <p>
                            If you did not request this,
                            please ignore this email.
                        </p>

                        <hr/>

                        <p style="color:#888;font-size:12px;">
                            Infinitio Digital | Infinitalk
                        </p>

                    </div>
                </body>
                </html>
                """.formatted(resetUrl);

        EmailRequest request =
                EmailRequest.builder()
                        .to(List.of(toEmail))
                        .subject(
                                "Reset Your Infinitalk Account Password"
                        )
                        .body(html)
                        .html(true)
                        .build();

        sendEmail(request);
    }
}
