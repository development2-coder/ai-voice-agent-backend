
package com.infinitio.aivoiceplatform.telephony.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.infinitio.aivoiceplatform.telephony.config.ExotelProperties;
import com.infinitio.aivoiceplatform.telephony.service.ExotelBridgeClient;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import com.infinitio.aivoiceplatform.call.entity.Call;
import com.infinitio.aivoiceplatform.call.repository.CallRepository;
import com.infinitio.aivoiceplatform.telephony.entity.WarmTransferSession;
import com.infinitio.aivoiceplatform.telephony.service.WarmTransferSessionService;
import com.infinitio.aivoiceplatform.telephony.service.TelephonyMediaSessionService;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class ExotelBridgeClientImpl implements ExotelBridgeClient {

    private final ExotelProperties properties;

    private final RestTemplate restTemplate = new RestTemplate();

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final WarmTransferSessionService warmTransferSessionService;
    private final CallRepository callRepository;
    private final TelephonyMediaSessionService telephonyMediaSessionService;

    /**
     * Creates an Exotel audio bridge.
     */
    @Override
    public String createBridge(
            String providerCallId,
            String customerLegSid,
            String supervisorLegSid) {

        if (customerLegSid == null || customerLegSid.isBlank()) {
            throw new IllegalArgumentException(
                    "Customer leg SID is required."
            );
        }

        if (supervisorLegSid == null || supervisorLegSid.isBlank()) {
            throw new IllegalArgumentException(
                    "Supervisor leg SID is required."
            );
        }

        if (customerLegSid.equals(supervisorLegSid)) {
            throw new IllegalArgumentException(
                    "Customer and supervisor leg SIDs cannot be identical."
            );
        }

        String url = accountUrl() + "/bridges";

        Map<String, Object> request = new HashMap<>();

        // Confirm this exact field name against Exotel's email.
        request.put(
                "leg_sids",
                java.util.List.of(customerLegSid, supervisorLegSid)
        );

        log.info(
                "Creating Exotel bridge with both answered legs. " +
                        "providerCallId={}, customerLegSid={}, supervisorLegSid={}",
                providerCallId,
                customerLegSid,
                supervisorLegSid
        );

        JsonNode response = post(url, request);

        String bridgeSid = findValue(response, "bridge_sid");

        if (bridgeSid == null || bridgeSid.isBlank()) {
            throw new IllegalStateException(
                    "Exotel bridge creation response did not contain bridge_sid. " +
                            "Response: " + response
            );
        }

        log.info(
                "Exotel bridge created successfully. providerCallId={}, bridgeSid={}",
                providerCallId,
                bridgeSid
        );

        return bridgeSid;
    }

    @Override
    public String getCustomerLegSid(String providerCallId) {

        if (providerCallId == null || providerCallId.isBlank()) {
            throw new IllegalArgumentException(
                    "Provider Call ID cannot be empty."
            );
        }

        Call call = callRepository
                .findByProviderCallId(providerCallId)
                .orElseThrow(() -> new IllegalStateException(
                        "Call not found for providerCallId: "
                                + providerCallId
                ));

        String customerLegSid = call.getProviderCustomerLegSid();

        if (customerLegSid == null || customerLegSid.isBlank()) {

            throw new IllegalStateException(
                    "Customer Leg SID is not available. " +
                            "Check the Exotel START event payload. " +
                            "providerCallId=" + providerCallId
            );
        }

        log.info(
                "Customer Leg SID retrieved successfully. " +
                        "providerCallId={}, customerLegSid={}",
                providerCallId,
                customerLegSid
        );

        return customerLegSid;
    }

    /**
     * Initiates an outbound supervisor leg.
     *
     * This API is asynchronous. The returned leg SID must be
     * stored and the supervisor-answer event must be awaited.
     */
    @Override
    public SupervisorCallResult dialSupervisor(
            String providerCallId,
            String supervisorNumber) {

        String url = accountUrl() + "/legs";

        Map<String, Object> request = new HashMap<>();

        request.put("contact_uri", supervisorNumber);
        request.put("exophone", properties.getCallerId());
        request.put(
                "leg_event_endpoint",
                properties.getLegEventEndpoint()
        );
        request.put(
                "timeout",
                properties.getSupervisorRingTimeout()
        );
        request.put("network_type", "pstn");
        request.put("custom_param", providerCallId);

        JsonNode response = post(url, request);

        String legSid = findValue(response, "leg_sid");

        if (legSid == null || legSid.isBlank()) {
            throw new IllegalStateException(
                    "Exotel did not return supervisor leg_sid. Response: " +
                            response
            );
        }

        log.info(
                "Supervisor leg created. providerCallId={}, supervisorLegSid={}",
                providerCallId,
                legSid
        );

        return new SupervisorCallResult(legSid);
    }

    /**
     * Plays the complaint announcement privately to the supervisor.
     */
    @Override
    public void playAnnouncement(
            String providerCallId,
            String supervisorLegSid,
            String announcementText) {

        String exoml =
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<Flow>"
                        + "<StartSay>"
                        + escapeXml(announcementText)
                        + "</StartSay>"
                        + "</Flow>";

        executeLegAction(
                supervisorLegSid,
                providerCallId,
                exoml
        );

        log.info(
                "Supervisor announcement submitted. "
                        + "providerCallId={}, supervisorLegSid={}",
                providerCallId,
                supervisorLegSid
        );
    }

    /**
     * Joins customer and supervisor to the bridge.
     *
     * This method intentionally fails until the call-state
     * repository is implemented. It must retrieve the persisted
     * bridge SID, customer leg SID and supervisor leg SID.
     */
//    @Override
//    public void joinCustomerAndSupervisor(String providerCallId) {
//
//        WarmTransferSession transfer =
//                warmTransferSessionService.getRequired(providerCallId);
//
//        String bridgeSid = requireValue(
//                transfer.getBridgeSid(),
//                "Bridge SID"
//        );
//
//        String customerLegSid = requireValue(
//                transfer.getCustomerLegSid(),
//                "Customer leg SID"
//        );
//
//        String supervisorLegSid = requireValue(
//                transfer.getSupervisorLegSid(),
//                "Supervisor leg SID"
//        );
//
//        if (customerLegSid.equals(supervisorLegSid)) {
//            throw new IllegalStateException(
//                    "Customer and supervisor leg SIDs cannot be identical."
//            );
//        }
//
//        log.info(
//                "Starting bridge connection. providerCallId={}, bridgeSid={}, " +
//                        "customerLegSid={}, supervisorLegSid={}",
//                providerCallId,
//                bridgeSid,
//                customerLegSid,
//                supervisorLegSid
//        );
//
//        warmTransferSessionService.updateStatus(
//                providerCallId,
//                "BRIDGE_CONNECTING"
//        );
//
//        // Join the customer to the bridge.
//        joinLegToBridge(
//                providerCallId,
//                customerLegSid,
//                bridgeSid,
//                "customer"
//        );
//
//        // Join the supervisor to the same bridge.
//        joinLegToBridge(
//                providerCallId,
//                supervisorLegSid,
//                bridgeSid,
//                "supervisor"
//        );
//
//        // Do not consider the transfer complete until both legs
//        // are confirmed as bridged by Exotel.
//        waitUntilBridged(customerLegSid);
//        waitUntilBridged(supervisorLegSid);
//
//        warmTransferSessionService.updateStatus(
//                providerCallId,
//                "BRIDGE_ESTABLISHED"
//        );
//
//        log.info(
//                "Customer and supervisor successfully joined to bridge. " +
//                        "providerCallId={}, bridgeSid={}",
//                providerCallId,
//                bridgeSid
//        );
//    }
//
//    private void joinLegToBridge(
//            String providerCallId,
//            String legSid,
//            String bridgeSid,
//            String participant) {
//
//        String exoml =
//                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
//                        "<Flow>" +
//                        "<JoinBridge bridgeSid=\"" + escapeXml(bridgeSid) +
//                        "\" absorbDtmf=\"false\">" +
//                        "</JoinBridge>" +
//                        "</Flow>";
//
//        executeLegAction(
//                legSid,
//                providerCallId + ":join:" + participant,
//                exoml
//        );
//
//        log.info(
//                "JoinBridge action submitted. providerCallId={}, " +
//                        "participant={}, legSid={}, bridgeSid={}",
//                providerCallId,
//                participant,
//                legSid,
//                bridgeSid
//        );
//    }

//    private void waitUntilBridged(String legSid) {
//
//        int maxAttempts = 20;
//        long delayMillis = 500;
//
//        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
//
//            String bridgeStatus = getBridgeStatus(legSid);
//
//            if ("bridged".equalsIgnoreCase(bridgeStatus)) {
//
//                log.info(
//                        "Exotel leg confirmed as bridged. legSid={}, attempt={}",
//                        legSid,
//                        attempt
//                );
//
//                return;
//            }
//
//            log.debug(
//                    "Waiting for Exotel bridge membership. " +
//                            "legSid={}, status={}, attempt={}",
//                    legSid,
//                    bridgeStatus,
//                    attempt
//            );
//
//            try {
//                Thread.sleep(delayMillis);
//            } catch (InterruptedException exception) {
//                Thread.currentThread().interrupt();
//
//                throw new IllegalStateException(
//                        "Interrupted while waiting for bridge membership.",
//                        exception
//                );
//            }
//        }
//
//        throw new IllegalStateException(
//                "Exotel did not confirm bridge membership for leg: " + legSid
//        );
//    }
//
//    private String getBridgeStatus(String legSid) {
//
//        String url = accountUrl()
//                + "/legs/"
//                + legSid
//                + "?fields=bridge_status";
//
//        try {
//
//            HttpEntity<Void> entity =
//                    new HttpEntity<>(createHeaders());
//
//            ResponseEntity<String> response =
//                    restTemplate.exchange(
//                            url,
//                            HttpMethod.GET,
//                            entity,
//                            String.class
//                    );
//
//            JsonNode root =
//                    objectMapper.readTree(response.getBody());
//
//            JsonNode data = root.path("response").path("data");
//
//            if (data.isMissingNode() || data.isNull()) {
//                data = root.path("data");
//            }
//
//            return data
//                    .path("additional_info")
//                    .path("bridge_status")
//                    .asText("");
//
//        } catch (Exception exception) {
//
//            throw new IllegalStateException(
//                    "Unable to verify Exotel bridge status for leg: " + legSid,
//                    exception
//            );
//        }
//    }

    private String requireValue(String value, String fieldName) {

        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    fieldName + " is missing from warm transfer session."
            );
        }

        return value.trim();
    }

    /**
     * Removes only the AI leg.
     *
     * Do not hang up the bridge or the customer/supervisor legs.
     */
    @Override
    public void removeAiLeg(String providerCallId) {

        WarmTransferSession transfer =
                warmTransferSessionService.getRequired(providerCallId);

        if (!"BRIDGE_ESTABLISHED".equalsIgnoreCase(
                transfer.getTransferStatus())) {

            throw new IllegalStateException(
                    "Cannot stop AI media before customer-supervisor bridge " +
                            "is established. Current status: " +
                            transfer.getTransferStatus()
            );
        }

        String customerLegSid = requireValue(
                transfer.getCustomerLegSid(),
                "Customer leg SID"
        );

        // Stop only the AI media stream running on the customer leg.
        String stopStreamExoml =
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                        "<Flow><StopStream></StopStream></Flow>";

        executeLegAction(
                customerLegSid,
                providerCallId + ":stop-ai-stream",
                stopStreamExoml
        );

        // Resolve the application Call ID to close its local AI WebSocket.
        Call call = callRepository
                .findByProviderCallId(providerCallId)
                .orElseThrow(() -> new IllegalStateException(
                        "Application call not found for providerCallId: "
                                + providerCallId
                ));

        telephonyMediaSessionService.closeSession(
                "EXOTEL",
                call.getPublicId(),
                "WARM_TRANSFER_AI_STREAM_STOPPED"
        );

        log.info(
                "AI media stream stopped. Customer and supervisor legs " +
                        "were not terminated. providerCallId={}, customerLegSid={}",
                providerCallId,
                customerLegSid
        );
    }

    /**
     * Supervisor unavailable fallback.
     */
    @Override
    public void handleSupervisorUnavailable(String providerCallId) {

        log.warn(
                "Supervisor unavailable. Transfer fallback required. "
                        + "providerCallId={}",
                providerCallId
        );

        // Do not hang up the customer call here.
        // The caller must continue with the configured AI fallback.
    }

    /**
     * Executes an ExoML action on an existing leg.
     */
    private void executeLegAction(
            String legSid,
            String actionName,
            String exoml) {

        String url = accountUrl()
                + "/legs/"
                + legSid
                + "/actions";

        Map<String, Object> request = new HashMap<>();

        request.put("action_custom_param", actionName);
        request.put("exoml", exoml);

        post(url, request);
    }

    /**
     * Executes an authenticated Exotel POST request.
     */
    private JsonNode post(
            String url,
            Map<String, Object> request) {

        try {

            HttpHeaders headers = createHeaders();

            HttpEntity<Map<String, Object>> entity =
                    new HttpEntity<>(request, headers);

            ResponseEntity<String> response =
                    restTemplate.exchange(
                            url,
                            HttpMethod.POST,
                            entity,
                            String.class
                    );

            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new IllegalStateException(
                        "Exotel API returned HTTP "
                                + response.getStatusCode()
                );
            }

            return objectMapper.readTree(response.getBody());

        } catch (RestClientException ex) {

            log.error(
                    "Exotel API request failed. url={}, error={}",
                    url,
                    ex.getMessage(),
                    ex
            );

            throw new IllegalStateException(
                    "Unable to execute Exotel API request.",
                    ex
            );

        } catch (Exception ex) {

            log.error(
                    "Unable to parse Exotel API response. url={}",
                    url,
                    ex
            );

            throw new IllegalStateException(
                    "Invalid Exotel API response.",
                    ex
            );
        }
    }

    private HttpHeaders createHeaders() {

        String credentials =
                properties.getApiKey()
                        + ":"
                        + properties.getApiToken();

        String encodedCredentials =
                Base64.getEncoder().encodeToString(
                        credentials.getBytes(StandardCharsets.UTF_8)
                );

        HttpHeaders headers = new HttpHeaders();

        headers.setContentType(MediaType.APPLICATION_JSON);

        headers.set(
                HttpHeaders.AUTHORIZATION,
                "Basic " + encodedCredentials
        );

        return headers;
    }

    private String accountUrl() {

        String baseUrl = properties.getBridgeApiBaseUrl();

        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException(
                    "Exotel Bridge API base URL is not configured."
            );
        }

        String accountSid = properties.getAccountSid();

        if (accountSid == null || accountSid.isBlank()) {
            throw new IllegalStateException(
                    "Exotel account SID is not configured."
            );
        }

        return baseUrl.replaceAll("/+$", "")
                + "/"
                + accountSid;
    }

    private String findValue(JsonNode root, String fieldName) {

        if (root == null) {
            return null;
        }

        if (root.hasNonNull(fieldName)) {
            return root.get(fieldName).asText();
        }

        return findValue(root.path("response"), fieldName) != null
                ? findValue(root.path("response"), fieldName)
                : findValue(root.path("data"), fieldName);
    }

    private String escapeXml(String value) {

        if (value == null) {
            return "";
        }

        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
