package com.infinitio.aivoiceplatform.telephony.provider.impl;

import java.io.StringReader;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

import org.springframework.http.HttpHeaders;
import org.springframework.web.util.UriComponentsBuilder;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import com.infinitio.aivoiceplatform.telephony.dto.request.*;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.infinitio.aivoiceplatform.telephony.config.ExotelProperties;
import com.infinitio.aivoiceplatform.telephony.constants.TelephonyConstants;
import com.infinitio.aivoiceplatform.telephony.dto.response.NormalizedCallEventDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.NumberResponseDto;
import com.infinitio.aivoiceplatform.telephony.dto.response.ProviderCallResponseDto;
import com.infinitio.aivoiceplatform.telephony.provider.TelephonyProvider;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import static org.apache.commons.lang3.StringUtils.firstNonBlank;

/**
 * Exotel implementation of the telephony provider.
 *
 * <p>
 * This class is responsible only for Exotel-specific
 * communication and provider-to-platform event normalization.
 * </p>
 *
 * <p>
 * Provider-specific statuses are converted into normalized
 * telephony events before they are returned to the application.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ExotelTelephonyProvider implements TelephonyProvider {

    private static final String PROVIDER_CODE =
            TelephonyConstants.PROVIDER_EXOTEL;

    private static final String CONNECT_CALL_PATH =
            "/v1/Accounts/{accountSid}/Calls/connect";

    /*
     * ---------------------------------------------------------
     * EXOTEL CALLBACK FIELDS
     * ---------------------------------------------------------
     */

    private static final String FIELD_FROM = "From";
    private static final String FIELD_CALLER_ID = "CallerId";
    private static final String FIELD_URL = "Url";
    private static final String FIELD_STATUS_CALLBACK = "StatusCallback";
    private static final String FIELD_CALL_SID = "CallSid";
    private static final String FIELD_STATUS = "Status";
    private static final String FIELD_RECORDING_URL = "RecordingUrl";
    private static final String FIELD_RECORDING_DURATION = "RecordingDuration";
    private static final String FIELD_DURATION = "Duration";
    private static final String FIELD_ON_CALL_DURATION = "OnCallDuration";
    private static final String FIELD_END_TIME = "EndTime";
    private static final String FIELD_RECORD = "Record";
    private static final String FIELD_RECORDING_CHANNELS = "RecordingChannels";
    //private static final String FIELD_STATUS_CALLBACK = "StatusCallback";
    private static final String FIELD_DATE_UPDATED = "DateUpdated";
    private static final String FIELD_TO = "To";

    private static final String FIELD_STREAM_URL = "StreamUrl";
    private static final String FIELD_STREAM_TYPE = "StreamType";
    //private static final String FIELD_RECORD = "Record";
    //private static final String FIELD_RECORDING_CHANNELS =
    //"RecordingChannels";
    private static final String FIELD_TIME_LIMIT = "TimeLimit";

    private static final String FIELD_STATUS_CALLBACK_EVENTS =
            "StatusCallbackEvents[]";

    private static final DateTimeFormatter EXOTEL_DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final RestClient exotelRestClient;

    private final ExotelProperties exotelProperties;

    private final ObjectMapper objectMapper;

    private static final String FIELD_PHONE_NUMBER =
            "PhoneNumber";

    private static final String FIELD_VOICE_URL =
            "VoiceUrl";

    private static final String FIELD_SMS_URL =
            "SMSUrl";

    private static final String FIELD_FRIENDLY_NAME =
            "FriendlyName";

    private static final String FIELD_ACTION =
            "Action";

    private static final String ACTION_HANGUP =
            "hangup";



    /**
     * Returns the provider code.
     *
     * @return provider code
     */
    @Override
    public String getProviderCode() {

        return PROVIDER_CODE;
    }

    /**
     * Places an outbound call through Exotel.
     *
     * <p>
     * Exotel first calls the destination number supplied in
     * the {@code From} field and uses the configured caller ID
     * as the displayed caller number.
     * </p>
     *
     * @param request outbound call request
     * @return provider call response
     */
    @Override
    public ProviderCallResponseDto placeOutboundCall(
            PlaceOutboundCallRequestDto request) {

        validateOutboundCallRequest(request);

        boolean realtime =
                request.getStreamUrl() != null
                        && !request.getStreamUrl().isBlank();

        log.info(
                "Placing outbound Exotel call. from={}, to={}, realtime={}",
                request.getFromNumber(),
                request.getToNumber(),
                realtime
        );

        MultiValueMap<String, String> formData =
                new LinkedMultiValueMap<>();

        /*
         * ---------------------------------------------------------
         * EXOTEL CONNECT API
         * ---------------------------------------------------------
         *
         * From:
         * Number Exotel should call first.
         *
         * CallerId:
         * Exotel number displayed to the destination.
         */

        formData.add(
                FIELD_FROM,
                request.getToNumber()
        );

        formData.add(
                FIELD_TO,
                request.getFromNumber()
        );

        formData.add(
                FIELD_CALLER_ID,
                request.getFromNumber()
        );

        if (realtime) {

            addRealtimeConfiguration(
                    formData,
                    request
            );

        } else {

            addApplicationFlowConfiguration(
                    formData
            );
        }

        addCallbackConfiguration(
                formData,
                request
        );

        log.info(
                "Sending Exotel outbound call configuration. " +
                        "realtime={}, callbackConfigured={}, " +
                        "callbackUrl={}, callbackEvents={}, " +
                        "record={}, recordingChannels={}",
                realtime,
                isCallbackConfigured(request),
                formData.getFirst(FIELD_STATUS_CALLBACK),
                formData.getFirst(FIELD_STATUS_CALLBACK_EVENTS),
                formData.getFirst(FIELD_RECORD),
                formData.getFirst(FIELD_RECORDING_CHANNELS)
        );

        String responseBody;

        try {

            responseBody =
                    exotelRestClient
                            .post()
                            .uri(
                                    CONNECT_CALL_PATH,
                                    exotelProperties.getAccountSid()
                            )
                            .headers(
                                    headers ->
                                            headers.setBasicAuth(
                                                    exotelProperties.getApiKey(),
                                                    exotelProperties.getApiToken()
                                            )
                            )
                            .contentType(
                                    MediaType.APPLICATION_FORM_URLENCODED
                            )
                            .body(formData)
                            .retrieve()
                            .body(String.class);

        } catch (RestClientResponseException exception) {

            String errorBody =
                    exception.getResponseBodyAsString();

            String exotelError =
                    parseExotelErrorResponse(
                            errorBody
                    );

            log.error(
                    "Exotel outbound call request failed. "
                            + "httpStatus={}, error={}",
                    exception.getStatusCode().value(),
                    exotelError
            );

            throw new IllegalStateException(
                    "Exotel outbound call failed. "
                            + exotelError,
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to send outbound call request to Exotel.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to send outbound call request to Exotel.",
                    exception
            );
        }

        log.debug(
                "Exotel outbound call response received."
        );

        return buildProviderCallResponse(
                responseBody
        );
    }

    /**
     * Validates the outbound call request.
     *
     * @param request outbound call request
     */
    private void validateOutboundCallRequest(
            PlaceOutboundCallRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Outbound call request is required."
            );
        }

        if (request.getFromNumber() == null
                || request.getFromNumber().isBlank()) {

            throw new IllegalArgumentException(
                    "Outbound call source number is required."
            );
        }

        if (request.getToNumber() == null
                || request.getToNumber().isBlank()) {

            throw new IllegalArgumentException(
                    "Outbound call destination number is required."
            );
        }

        if (exotelProperties.getAccountSid() == null
                || exotelProperties.getAccountSid().isBlank()) {

            throw new IllegalStateException(
                    "Exotel account SID is not configured."
            );
        }

        if (exotelProperties.getApiKey() == null
                || exotelProperties.getApiKey().isBlank()
                || exotelProperties.getApiToken() == null
                || exotelProperties.getApiToken().isBlank()) {

            throw new IllegalStateException(
                    "Exotel API credentials are not configured."
            );
        }
    }

    /**
     * Adds realtime streaming configuration to the Exotel
     * outbound request.
     *
     * @param formData Exotel form data
     * @param request outbound call request
     */
    private void addRealtimeConfiguration(
            MultiValueMap<String, String> formData,
            PlaceOutboundCallRequestDto request) {

        formData.add(
                FIELD_STREAM_URL,
                request.getStreamUrl()
        );

        String streamType =
                request.getStreamType();

        if (streamType == null
                || streamType.isBlank()) {

            streamType =
                    exotelProperties.getStreamType();
        }

        if (streamType != null
                && !streamType.isBlank()) {

            formData.add(
                    FIELD_STREAM_TYPE,
                    streamType
            );
        }

        Boolean record =
                request.getRecord();

        if (record == null) {

            record =
                    exotelProperties.getRecord();
        }

        if (record != null) {

            formData.add(
                    FIELD_RECORD,
                    String.valueOf(record)
            );
        }

        String recordingChannels =
                request.getRecordingChannels();

        if (recordingChannels == null
                || recordingChannels.isBlank()) {

            recordingChannels =
                    exotelProperties.getRecordingChannels();
        }

        if (recordingChannels != null
                && !recordingChannels.isBlank()) {

            formData.add(
                    FIELD_RECORDING_CHANNELS,
                    recordingChannels
            );
        }

        Integer timeLimit =
                request.getTimeLimit();

        if (timeLimit == null) {

            timeLimit =
                    exotelProperties.getTimeLimit();
        }

        if (timeLimit != null) {

            formData.add(
                    FIELD_TIME_LIMIT,
                    String.valueOf(timeLimit)
            );
        }
    }

    /**
     * Adds the configured Exotel application flow.
     *
     * @param formData Exotel form data
     */
    private void addApplicationFlowConfiguration(
            MultiValueMap<String, String> formData) {

        String appUrl =
                exotelProperties.getAppUrl();

        if (appUrl == null
                || appUrl.isBlank()) {

            throw new IllegalStateException(
                    "Exotel application URL is not configured."
            );
        }

        formData.add(
                FIELD_URL,
                appUrl
        );
    }

    /**
     * Adds Exotel callback configuration.
     *
     * @param formData Exotel form data
     * @param request outbound call request
     */
    /**
     * Adds Exotel callback configuration.
     *
     * @param formData Exotel form data
     * @param request outbound call request
     */
    private void addCallbackConfiguration(
            MultiValueMap<String, String> formData,
            PlaceOutboundCallRequestDto request) {

        String callbackUrl =
                request.getCallbackUrl();

        if (callbackUrl == null
                || callbackUrl.isBlank()) {

            callbackUrl =
                    exotelProperties.getStatusCallbackUrl();
        }

        if (callbackUrl == null
                || callbackUrl.isBlank()) {

            log.error(
                    "Exotel status callback URL is not configured."
            );

            return;
        }

        formData.add(
                FIELD_STATUS_CALLBACK,
                callbackUrl
        );

        /*
         * Explicitly request the terminal callback.
         * This callback is sent after the call is completed
         * and is where the RecordingUrl can be received.
         */
        formData.add(
                FIELD_STATUS_CALLBACK_EVENTS,
                "answered"
        );

        formData.add(
                FIELD_STATUS_CALLBACK_EVENTS,
                "terminal"
        );

        log.info(
                "Exotel status callback configured. "
                        + "callbackUrl={}, callbackEvents={}",
                callbackUrl,
                formData.get(FIELD_STATUS_CALLBACK_EVENTS)
        );
    }

    /**
     * Checks whether a callback URL is configured.
     *
     * @param request outbound call request
     * @return true when callback URL is configured
     */
    private boolean isCallbackConfigured(
            PlaceOutboundCallRequestDto request) {

        if (request.getCallbackUrl() != null
                && !request.getCallbackUrl().isBlank()) {

            return true;
        }

        return exotelProperties.getStatusCallbackUrl() != null
                && !exotelProperties.getStatusCallbackUrl().isBlank();
    }

    /**
     * Converts an Exotel response into a provider-neutral DTO.
     *
     * @param responseBody Exotel response
     * @return provider call response
     */
    private ProviderCallResponseDto buildProviderCallResponse(
            String responseBody) {

        if (responseBody == null
                || responseBody.isBlank()) {

            throw new IllegalStateException(
                    "Exotel returned an empty call response."
            );
        }

        String trimmedResponse =
                responseBody.trim();

        if (trimmedResponse.startsWith("<")) {

            return buildProviderCallResponseFromXml(
                    trimmedResponse
            );
        }

        if (trimmedResponse.startsWith("{")
                || trimmedResponse.startsWith("[")) {

            return buildProviderCallResponseFromJson(
                    trimmedResponse
            );
        }

        throw new IllegalStateException(
                "Unknown Exotel call response format."
        );
    }

    /**
     * Parses an Exotel XML success response.
     *
     * @param responseBody XML response
     * @return provider call response
     */
    private ProviderCallResponseDto buildProviderCallResponseFromXml(
            String responseBody) {

        try {

            Document document =
                    parseXmlDocument(
                            responseBody
                    );

            String errorMessage =
                    getXmlElementText(
                            document,
                            "Message"
                    );

            NodeList restExceptionNodes =
                    document.getElementsByTagName(
                            "RestException"
                    );

            if (restExceptionNodes.getLength() > 0) {

                String errorStatus =
                        getXmlElementText(
                                document,
                                "Status"
                        );

                throw new IllegalStateException(
                        "Exotel rejected the call. "
                                + "status="
                                + firstNonBlank(
                                errorStatus,
                                "unknown"
                        )
                                + ", message="
                                + firstNonBlank(
                                errorMessage,
                                "Unknown Exotel error"
                        )
                );
            }

            String providerCallId =
                    firstNonBlank(
                            getXmlElementText(
                                    document,
                                    "Sid"
                            ),
                            getXmlElementText(
                                    document,
                                    "CallSid"
                            )
                    );

            String status =
                    getXmlElementText(
                            document,
                            "Status"
                    );

            if (providerCallId == null) {

                throw new IllegalStateException(
                        "Exotel response did not contain "
                                + "a call identifier."
                );
            }

            log.info(
                    "Exotel outbound call response parsed. "
                            + "providerCallId={}, providerStatus={}",
                    providerCallId,
                    status
            );

            return ProviderCallResponseDto.builder()
                    .provider(PROVIDER_CODE)
                    .providerCallId(providerCallId)
                    .status(status)
                    .build();

        } catch (IllegalStateException exception) {

            throw exception;

        } catch (Exception exception) {

            log.error(
                    "Unable to parse Exotel XML call response.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse Exotel XML call response.",
                    exception
            );
        }
    }

    /**
     * Parses an Exotel JSON response.
     *
     * @param responseBody JSON response
     * @return provider call response
     */
    private ProviderCallResponseDto buildProviderCallResponseFromJson(
            String responseBody) {

        try {

            JsonNode root =
                    objectMapper.readTree(
                            responseBody
                    );

            JsonNode callNode =
                    root.path("Call");

            String providerCallId =
                    firstNonBlank(
                            callNode.path("Sid")
                                    .asText(null),
                            callNode.path("CallSid")
                                    .asText(null),
                            root.path("Sid")
                                    .asText(null),
                            root.path("CallSid")
                                    .asText(null)
                    );

            String status =
                    firstNonBlank(
                            callNode.path("Status")
                                    .asText(null),
                            root.path("Status")
                                    .asText(null)
                    );

            if (providerCallId == null) {

                throw new IllegalStateException(
                        "Exotel JSON response did not contain "
                                + "a call identifier."
                );
            }

            log.info(
                    "Exotel JSON outbound call response parsed. "
                            + "providerCallId={}, providerStatus={}",
                    providerCallId,
                    status
            );

            return ProviderCallResponseDto.builder()
                    .provider(PROVIDER_CODE)
                    .providerCallId(providerCallId)
                    .status(status)
                    .build();

        } catch (Exception exception) {

            log.error(
                    "Unable to parse Exotel JSON call response.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse Exotel JSON call response.",
                    exception
            );
        }
    }

    /**
     * Parses an XML response securely.
     *
     * @param responseBody XML response
     * @return parsed XML document
     * @throws Exception when XML parsing fails
     */
    private Document parseXmlDocument(
            String responseBody) throws Exception {

        DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();

        factory.setFeature(
                XMLConstants.FEATURE_SECURE_PROCESSING,
                true
        );

        factory.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true
        );

        factory.setFeature(
                "http://xml.org/sax/features/external-general-entities",
                false
        );

        factory.setFeature(
                "http://xml.org/sax/features/external-parameter-entities",
                false
        );

        factory.setFeature(
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                false
        );

        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);

        DocumentBuilder builder =
                factory.newDocumentBuilder();

        return builder.parse(
                new InputSource(
                        new StringReader(
                                responseBody
                        )
                )
        );
    }

    /**
     * Extracts an XML element's text.
     *
     * @param document XML document
     * @param elementName element name
     * @return element value
     */
    private String getXmlElementText(
            Document document,
            String elementName) {

        NodeList nodes =
                document.getElementsByTagName(
                        elementName
                );

        if (nodes.getLength() == 0) {

            return null;
        }

        Node node =
                nodes.item(0);

        if (node == null) {

            return null;
        }

        String value =
                node.getTextContent();

        if (value == null) {

            return null;
        }

        value =
                value.trim();

        return value.isBlank()
                ? null
                : value;
    }

    /**
     * Parses an Exotel error response.
     *
     * @param responseBody Exotel error response
     * @return readable error
     */
    private String parseExotelErrorResponse(
            String responseBody) {

        if (responseBody == null
                || responseBody.isBlank()) {

            return "Empty response from Exotel.";
        }

        String trimmed =
                responseBody.trim();

        if (trimmed.startsWith("<")) {

            try {

                Document document =
                        parseXmlDocument(
                                trimmed
                        );

                String status =
                        getXmlElementText(
                                document,
                                "Status"
                        );

                String message =
                        getXmlElementText(
                                document,
                                "Message"
                        );

                return firstNonBlank(
                        message,
                        status != null
                                ? "Exotel returned status "
                                + status
                                : "Unknown Exotel XML error."
                );

            } catch (Exception exception) {

                log.warn(
                        "Unable to parse Exotel XML error response.",
                        exception
                );
            }
        }

        if (trimmed.startsWith("{")
                || trimmed.startsWith("[")) {

            try {

                JsonNode root =
                        objectMapper.readTree(
                                trimmed
                        );

                String message =
                        root.path("Message")
                                .asText(null);

                if (message == null) {

                    message =
                            root.path("message")
                                    .asText(null);
                }

                if (message != null
                        && !message.isBlank()) {

                    return message;
                }

            } catch (Exception exception) {

                log.debug(
                        "Unable to parse Exotel JSON error response.",
                        exception
                );
            }
        }

        return trimmed.length() > 500
                ? trimmed.substring(0, 500)
                : trimmed;
    }

    /**
     * Provisions a telephony number.
     *
     * @param request number provisioning request
     * @return number response
     */
    /**
     * Provisions an Exotel phone number.
     *
     * <p>
     * Exotel requires the caller to first identify an available
     * ExoPhone and then submit that specific phone number to the
     * IncomingPhoneNumbers API.
     * </p>
     *
     * @param request number provisioning request
     * @return provisioned number response
     */
    @Override
    public NumberResponseDto provisionNumber(
            ProvisionNumberRequestDto request) {

        validateProvisionNumberRequest(request);
        validateNumberApiConfiguration();

        String path =
                exotelProperties
                        .getIncomingPhoneNumbersPath()
                        .replace(
                                "{accountSid}",
                                exotelProperties.getAccountSid()
                        );

        String requestUrl =
                exotelProperties.getBaseUrl() + path;

        MultiValueMap<String, String> formData =
                new LinkedMultiValueMap<>();

        formData.add(
                FIELD_PHONE_NUMBER,
                request.getPhoneNumber()
        );

        if (request.getVoiceUrl() != null
                && !request.getVoiceUrl().isBlank()) {

            formData.add(
                    FIELD_VOICE_URL,
                    request.getVoiceUrl()
            );
        }

        if (request.getSmsUrl() != null
                && !request.getSmsUrl().isBlank()) {

            formData.add(
                    FIELD_SMS_URL,
                    request.getSmsUrl()
            );
        }

        if (request.getFriendlyName() != null
                && !request.getFriendlyName().isBlank()) {

            formData.add(
                    FIELD_FRIENDLY_NAME,
                    request.getFriendlyName()
            );
        }

        log.info(
                "Provisioning Exotel phone number. "
                        + "phoneNumber={}, friendlyName={}",
                request.getPhoneNumber(),
                request.getFriendlyName()
        );

        try {

            String response =
                    exotelRestClient
                            .post()
                            .uri(requestUrl)
                            .headers(
                                    headers ->
                                            headers.setBasicAuth(
                                                    exotelProperties.getApiKey(),
                                                    exotelProperties.getApiToken()
                                            )
                            )
                            .contentType(
                                    MediaType.APPLICATION_FORM_URLENCODED
                            )
                            .body(formData)
                            .retrieve()
                            .body(String.class);

            NumberResponseDto numberResponse =
                    parseProvisionedPhoneNumber(
                            response
                    );

            log.info(
                    "Exotel phone number provisioned successfully. "
                            + "phoneNumber={}, providerNumberId={}",
                    numberResponse.getE164Number(),
                    numberResponse.getProviderNumberId()
            );

            return numberResponse;

        } catch (RestClientResponseException exception) {

            String errorBody =
                    exception.getResponseBodyAsString();

            String exotelError =
                    parseExotelErrorResponse(
                            errorBody
                    );

            log.error(
                    "Exotel phone-number provisioning failed. "
                            + "httpStatus={}, error={}",
                    exception.getStatusCode().value(),
                    exotelError
            );

            throw new IllegalStateException(
                    "Unable to provision phone number through Exotel. "
                            + exotelError,
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to provision Exotel phone number.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to provision phone number through Exotel.",
                    exception
            );
        }
    }

    /**
     * Transfers an active call.
     *
     * @param request transfer request
     */
    /**
     * Executes the Exotel-specific part of an application-controlled
     * active call transfer.
     *
     * <p>
     * Exotel does not expose an active-call transfer REST operation
     * that should be invoked from this provider adapter. The active
     * Voicebot media session is closed by the application transfer
     * service, allowing Exotel to continue with the next configured
     * applet. That applet calls the application's transfer endpoint
     * to retrieve the destination selected by the Flow.
     * </p>
     *
     * <p>
     * This method therefore validates and records the provider-side
     * transfer execution point without creating a new call through
     * the Exotel Connect API.
     * </p>
     *
     * @param request transfer request
     */
    @Override
    public void transferCall(
            TransferCallRequestDto request) {

        if (request == null) {

            log.error(
                    "Cannot execute Exotel transfer because "
                            + "transfer request is null."
            );

            throw new IllegalArgumentException(
                    "Transfer request is required."
            );
        }

        if (request.getProviderCallId() == null
                || request.getProviderCallId().isBlank()) {

            log.error(
                    "Cannot execute Exotel transfer because "
                            + "provider call ID is missing."
            );

            throw new IllegalArgumentException(
                    "Provider call ID is required for transfer."
            );
        }

        if (request.getDestination() == null || request.getDestination().isBlank()) {
            if (!"WARM".equalsIgnoreCase(request.getTransferMode())
                    || !"HANGUP".equalsIgnoreCase(request.getFallbackStrategy())) {
                throw new IllegalArgumentException(
                        "Destination is required unless WARM transfer uses HANGUP fallback.");
            }
            log.warn("No supervisor destination assigned; Connect will enter its no-dial branch. providerCallId={}",
                    request.getProviderCallId());
            return;
        }

        log.info(
                "Exotel application-controlled transfer prepared. "
                        + "providerCallId={}, destination={}",
                request.getProviderCallId(),
                request.getDestination()
        );

        /*
         * The actual Exotel handoff is performed through the configured
         * Exotel application flow:
         *
         * 1. Active Voicebot WebSocket is closed.
         * 2. Exotel continues to the next applet.
         * 3. Exotel invokes our transfer endpoint.
         * 4. Our application returns the persisted destination.
         * 5. Exotel Connect/Dial applet connects the destination.
         *
         * Do not call Calls/connect here because that would create
         * another outbound call rather than transfer the active call.
         */
    }

    /**
     * Hangs up an active call.
     *
     * @param request hangup request
     */
    /**
     * Hangs up all active legs belonging to an Exotel call.
     *
     * <p>
     * Exotel requires the active leg identifiers to perform the
     * hangup operation. Therefore the implementation first retrieves
     * the active legs for the supplied CallSid and then sends the
     * hangup action to each active leg.
     * </p>
     *
     * @param request hangup request
     */
    @Override
    public void hangupCall(HangupCallRequestDto request) {

        validateHangupRequest(request);
        validateHangupApiConfiguration();

        String callSid = request.getProviderCallId();

        log.info(
                "Starting Exotel call hangup. callSid={}",
                callSid
        );

        List<String> legSids = getCallLegSids(callSid);

        /*
         * No legs does not necessarily mean the call is disconnected.
         * Verify the parent call status before deciding.
         */
        if (legSids == null || legSids.isEmpty()) {

            NormalizedCallEventDto details = getCallDetails(callSid);

            String status = details != null
                    ? details.getEvent()
                    : null;

            if (isTerminalProviderEvent(status)) {

                log.info(
                        "Exotel call is already terminated. "
                                + "callSid={}, status={}",
                        callSid,
                        status
                );

                return;
            }

            log.warn(
                    "No Exotel call legs returned and call is not "
                            + "confirmed terminal. callSid={}, status={}",
                    callSid,
                    status
            );

            throw new IllegalStateException(
                    "No active Exotel call legs were returned and "
                            + "provider status is not terminal."
            );
        }

        int successfulHangups = 0;

        List<String> failedLegs = new ArrayList<>();

        /*
         * Avoid duplicate leg requests.
         */
        for (String legSid : new LinkedHashSet<>(legSids)) {

            if (legSid == null || legSid.isBlank()) {
                continue;
            }

            try {

                hangupExotelLeg(callSid, legSid);

                successfulHangups++;

                log.info(
                        "Exotel call leg hangup request accepted. "
                                + "callSid={}, legSid={}",
                        callSid,
                        legSid
                );

            } catch (RuntimeException exception) {

                failedLegs.add(legSid);

                log.error(
                        "Exotel call leg hangup failed. "
                                + "callSid={}, legSid={}",
                        callSid,
                        legSid,
                        exception
                );
            }
        }

        /*
         * Do not report success if any leg failed.
         */
        if (!failedLegs.isEmpty() || successfulHangups == 0) {

            throw new IllegalStateException(
                    "Exotel hangup was not accepted for all call legs. "
                            + "successfulLegs=" + successfulHangups
                            + ", failedLegs=" + failedLegs
            );
        }

        log.info(
                "Exotel hangup requests accepted for all legs. "
                        + "callSid={}, totalLegs={}, successfulHangups={}",
                callSid,
                legSids.size(),
                successfulHangups
        );
    }

    /**
     * Normalizes an Exotel call status callback.
     *
     * @param payload provider callback payload
     * @return normalized call event
     */
    @Override
    public NormalizedCallEventDto normalizeCallEvent(String payload) {

        log.info("Normalizing Exotel call webhook.");

        Map<String, String> callbackParameters =
                parseCallbackPayload(payload);

        String callSid = callbackParameters.get(FIELD_CALL_SID);
        String status = callbackParameters.get(FIELD_STATUS);
        String fromNumber = callbackParameters.get(FIELD_FROM);
        String toNumber = callbackParameters.get(FIELD_TO);
        String recordingUrl = callbackParameters.get(FIELD_RECORDING_URL);

        Instant timestamp = parseTimestamp(
                callbackParameters.get(FIELD_DATE_UPDATED)
        );

        String endTimeValue = callbackParameters.get(FIELD_END_TIME);

        Instant endTimestamp = endTimeValue == null
                || endTimeValue.isBlank()
                ? null
                : parseTimestamp(endTimeValue);

        Integer recordingDurationSeconds = parseRecordingDuration(
                callbackParameters.get(FIELD_RECORDING_DURATION)
        );

        Integer callDurationSeconds = parseDurationSeconds(
                firstNonBlank(
                        callbackParameters.get(FIELD_ON_CALL_DURATION),
                        callbackParameters.get(FIELD_DURATION)
                )
        );

        String event = resolveEvent(status);

        log.info(
                "Exotel webhook normalized. callSid={}, status={}, "
                        + "event={}, callDurationSeconds={}, "
                        + "recordingDurationSeconds={}",
                callSid,
                status,
                event,
                callDurationSeconds,
                recordingDurationSeconds
        );

        return NormalizedCallEventDto.builder()
                .event(event)
                .provider(PROVIDER_CODE)
                .providerEventId(callSid)
                .providerCallId(callSid)
                .fromNumber(fromNumber)
                .toNumber(toNumber)
                .timestamp(timestamp)
                .endTimestamp(endTimestamp)
                .callDurationSeconds(callDurationSeconds)
                .recordingUrl(recordingUrl)
                .recordingDurationSeconds(recordingDurationSeconds)
                .payload(payload)
                .build();
    }

    /**
     * Parses the actual call duration returned by Exotel.
     *
     * @param value provider duration in seconds
     * @return non-negative duration, or null when unavailable
     */
    /**
     * Parses a call duration supplied by Exotel, in seconds.
     *
     * @param value provider duration
     * @return duration in seconds, or null when unavailable
     */
    private Integer parseDurationSeconds(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            int duration = Integer.parseInt(value.trim());

            return duration >= 0 ? duration : null;

        } catch (NumberFormatException exception) {
            log.warn(
                    "Unable to parse Exotel call duration. value={}",
                    value
            );

            return null;
        }
    }

    /**
     * Retrieves the latest call details from Exotel.
     *
     * <p>
     * This method is used as a fallback when the Exotel
     * status callback is not received by the application.
     * </p>
     *
     * <p>
     * Exotel returns the Call Details response as XML.
     * The response contains the RecordingUrl when the
     * recording has become available.
     * </p>
     *
     * @param providerCallId Exotel CallSid
     * @return normalized call details
     */
    @Override
    public NormalizedCallEventDto getCallDetails(
            String providerCallId) {

        if (providerCallId == null
                || providerCallId.isBlank()) {

            throw new IllegalArgumentException(
                    "Provider call ID must not be blank."
            );
        }

        if (exotelProperties.getCallDetailsPath() == null
                || exotelProperties.getCallDetailsPath().isBlank()) {

            throw new IllegalStateException(
                    "Exotel call details path is not configured."
            );
        }

        String path =
                exotelProperties
                        .getCallDetailsPath()
                        .replace(
                                "{accountSid}",
                                exotelProperties.getAccountSid()
                        )
                        .replace(
                                "{callSid}",
                                providerCallId
                        );

        String requestUrl =
                exotelProperties.getBaseUrl() + path;

        log.info(
                "Fetching Exotel call details. "
                        + "callSid={}, url={}",
                providerCallId,
                requestUrl
        );

        try {

            String response =
                    exotelRestClient
                            .get()
                            .uri(requestUrl)
                            .headers(
                                    headers -> {
                                        headers.setBasicAuth(
                                                exotelProperties.getApiKey(),
                                                exotelProperties.getApiToken()
                                        );

                                        headers.set(
                                                "Accept",
                                                MediaType.APPLICATION_JSON_VALUE
                                        );
                                    }
                            )
                            .retrieve()
                            .body(String.class);

            if (response == null
                    || response.isBlank()) {

                log.warn(
                        "Exotel call details response is empty. "
                                + "callSid={}",
                        providerCallId
                );

                return null;
            }

            /*
             * IMPORTANT:
             * Log only a small portion of the response.
             * Never log the complete recording URL or credentials.
             */
            String responsePreview =
                    response.length() > 500
                            ? response.substring(0, 500)
                            : response;

            log.info(
                    "Exotel call details response received. "
                            + "callSid={}, responseLength={}, "
                            + "responsePreview={}",
                    providerCallId,
                    response.length(),
                    responsePreview
            );

            /*
             * Exotel Call Details API normally returns XML.
             * Validate the response before sending it to the XML parser.
             */
            /*
             * The configured Exotel Call Details endpoint uses
             * the .json suffix, therefore parse the response as JSON.
             *
             * Exotel returns the call record inside the "Calls"
             * array for this API.
             */
            String trimmedResponse =
                    response
                            .replace("\uFEFF", "")
                            .trim();

            if (trimmedResponse.startsWith("{")
                    || trimmedResponse.startsWith("[")) {

                return parseCallDetailsJsonResponse(
                        trimmedResponse,
                        providerCallId
                );
            }

            if (trimmedResponse.startsWith("<")) {

                log.info(
                        "Exotel call details response is XML. "
                                + "Parsing XML response. callSid={}",
                        providerCallId
                );

                return parseCallDetailsResponse(
                        trimmedResponse,
                        providerCallId
                );
            }

            log.error(
                    "Unknown Exotel call details response format. "
                            + "callSid={}, responsePreview={}",
                    providerCallId,
                    responsePreview
            );

            return null;

        } catch (RestClientResponseException exception) {

            String errorBody =
                    exception.getResponseBodyAsString();

            String errorPreview =
                    errorBody == null
                            ? null
                            : errorBody.length() > 500
                            ? errorBody.substring(0, 500)
                            : errorBody;

            log.error(
                    "Exotel call details request failed. "
                            + "callSid={}, httpStatus={}, "
                            + "response={}",
                    providerCallId,
                    exception.getStatusCode().value(),
                    errorPreview
            );

            throw new IllegalStateException(
                    "Unable to retrieve Exotel call details.",
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Failed to retrieve Exotel call details. "
                            + "callSid={}",
                    providerCallId,
                    exception
            );

            throw new IllegalStateException(
                    "Unable to retrieve Exotel call details.",
                    exception
            );
        }
    }

    /**
     * Parses the JSON response returned by the Exotel
     * Call Details API.
     *
     * @param response JSON response
     * @param providerCallId expected Exotel CallSid
     * @return normalized call details
     */
    private NormalizedCallEventDto parseCallDetailsJsonResponse(
            String response,
            String providerCallId) {

        try {

            JsonNode root =
                    objectMapper.readTree(
                            response
                    );

            JsonNode callsNode =
                    root.path("Calls");

            if (!callsNode.isArray()
                    || callsNode.isEmpty()) {

                log.warn(
                        "Exotel call details JSON does not contain "
                                + "any call records. callSid={}",
                        providerCallId
                );

                return null;
            }

            JsonNode callNode =
                    callsNode.get(0);

            String callSid =
                    getJsonText(
                            callNode,
                            "Sid"
                    );

            if (callSid == null
                    || callSid.isBlank()) {

                callSid =
                        providerCallId;
            }

            String status =
                    getJsonText(
                            callNode,
                            "Status"
                    );

            String fromNumber =
                    getJsonText(
                            callNode,
                            "From"
                    );

            String toNumber =
                    getJsonText(
                            callNode,
                            "To"
                    );

            String dateUpdated =
                    getJsonText(
                            callNode,
                            "DateUpdated"
                    );

            String recordingUrl = firstNonBlank(
                    getJsonText(callNode, "RecordingUrl"),
                    getJsonText(callNode, "recording_url"),
                    getJsonText(callNode, "PreSignedRecordingUrl"),
                    getJsonText(callNode, "pre_signed_recording_url")
            );

            Integer callDurationSeconds = parseDurationSeconds(
                    firstNonBlank(
                            getJsonText(callNode, "Duration"),
                            getJsonText(callNode, "duration")
                    )
            );

            Integer recordingDurationSeconds = parseRecordingDuration(
                    firstNonBlank(
                            getJsonText(callNode, "RecordingDuration"),
                            getJsonText(callNode, "recording_duration")
                    )
            );

            String endTimeValue = firstNonBlank(
                    getJsonText(callNode, "EndTime"),
                    getJsonText(callNode, "end_time")
            );

            Instant endTimestamp = endTimeValue == null
                    ? null
                    : parseTimestamp(endTimeValue);

            String event =
                    resolveEvent(
                            status
                    );

            log.info(
                    "Exotel call details JSON parsed. "
                            + "callSid={}, status={}, "
                            + "normalizedEvent={}, "
                            + "recordingUrlAvailable={}, "
                            + "callDurationSeconds={}, "
                            + "recordingDurationSeconds={}",
                    callSid,
                    status,
                    event,
                    recordingUrl != null
                            && !recordingUrl.isBlank(),
                    callDurationSeconds,
                    recordingDurationSeconds
            );

            return NormalizedCallEventDto.builder()
                    .event(event)
                    .provider(PROVIDER_CODE)
                    .providerEventId(callSid)
                    .providerCallId(callSid)
                    .fromNumber(fromNumber)
                    .toNumber(toNumber)
                    .timestamp(
                            parseTimestamp(
                                    dateUpdated
                            )
                    )
                    .endTimestamp(endTimestamp)
                    .callDurationSeconds(callDurationSeconds)
                    .recordingUrl(recordingUrl)
                    .recordingDurationSeconds(recordingDurationSeconds)
                    .payload(response)
                    .build();

        } catch (Exception exception) {

            log.error(
                    "Failed to parse Exotel call details JSON. "
                            + "callSid={}",
                    providerCallId,
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse Exotel call details JSON.",
                    exception
            );
        }
    }

    /**
     * Reads a text value from a JSON object.
     *
     * @param node JSON object
     * @param fieldName field name
     * @return trimmed text value or null
     */
    private String getJsonText(
            JsonNode node,
            String fieldName) {

        if (node == null
                || fieldName == null
                || fieldName.isBlank()) {

            return null;
        }

        JsonNode value =
                node.get(fieldName);

        if (value == null
                || value.isNull()) {

            return null;
        }

        String text =
                value.asText();

        if (text == null) {

            return null;
        }

        text =
                text.trim();

        return text.isBlank()
                ? null
                : text;
    }


    /**
     * Parses the XML response returned by the Exotel
     * Call Details API.
     *
     * @param response XML response
     * @param providerCallId expected Exotel CallSid
     * @return normalized call event
     */
    private NormalizedCallEventDto parseCallDetailsResponse(
            String response,
            String providerCallId) {

        try {

            DocumentBuilderFactory factory =
                    DocumentBuilderFactory.newInstance();

            /*
             * Secure XML parser configuration.
             */
            factory.setFeature(
                    XMLConstants.FEATURE_SECURE_PROCESSING,
                    true
            );

            factory.setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl",
                    true
            );

            factory.setFeature(
                    "http://xml.org/sax/features/external-general-entities",
                    false
            );

            factory.setFeature(
                    "http://xml.org/sax/features/external-parameter-entities",
                    false
            );

            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            DocumentBuilder builder =
                    factory.newDocumentBuilder();

            Document document =
                    builder.parse(
                            new InputSource(
                                    new StringReader(response)
                            )
                    );

            String callSid =
                    getXmlElementValue(
                            document,
                            "Sid"
                    );

            if (callSid == null
                    || callSid.isBlank()) {

                callSid = providerCallId;
            }

            String status =
                    getXmlElementValue(
                            document,
                            "Status"
                    );

            String fromNumber =
                    getXmlElementValue(
                            document,
                            "From"
                    );

            String toNumber =
                    getXmlElementValue(
                            document,
                            "To"
                    );

            log.info(
                    "Parsed Exotel call identity. expectedCallSid={}, " +
                            "responseCallSid={}, from={}, to={}",
                    providerCallId,
                    callSid,
                    fromNumber,
                    toNumber
            );

            String dateUpdated =
                    getXmlElementValue(
                            document,
                            "DateUpdated"
                    );

            String recordingUrl = getXmlElementValue(
                    document,
                    "RecordingUrl"
            );

            Integer callDurationSeconds = parseDurationSeconds(
                    getXmlElementValue(document, "Duration")
            );

            Integer recordingDurationSeconds = parseRecordingDuration(
                    getXmlElementValue(document, "RecordingDuration")
            );

            String endTimeValue = getXmlElementValue(
                    document,
                    "EndTime"
            );

            Instant endTimestamp = endTimeValue == null
                    ? null
                    : parseTimestamp(endTimeValue);

            String event =
                    resolveEvent(
                            status
                    );

            log.info(
                    "Exotel call details parsed. "
                            + "callSid={}, status={}, "
                            + "recordingUrlAvailable={}, "
                            + "callDurationSeconds={}, "
                            + "recordingDurationSeconds={}",
                    callSid,
                    status,
                    recordingUrl != null
                            && !recordingUrl.isBlank(),
                    callDurationSeconds,
                    recordingDurationSeconds
            );

            return NormalizedCallEventDto.builder()
                    .event(event)
                    .provider(PROVIDER_CODE)
                    .providerEventId(callSid)
                    .providerCallId(callSid)
                    .fromNumber(fromNumber)
                    .toNumber(toNumber)
                    .timestamp(
                            parseTimestamp(
                                    dateUpdated
                            )
                    )
                    .endTimestamp(endTimestamp)
                    .callDurationSeconds(callDurationSeconds)
                    .recordingUrl(recordingUrl)
                    .recordingDurationSeconds(recordingDurationSeconds)
                    .payload(response)
                    .build();

        } catch (Exception exception) {

            log.error(
                    "Failed to parse Exotel call details response. "
                            + "callSid={}",
                    providerCallId,
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse Exotel call details response.",
                    exception
            );
        }
    }

    /**
     * Reads the text value of an XML element.
     *
     * @param document XML document
     * @param tagName XML element name
     * @return element text or null
     */
    private String getXmlElementValue(
            Document document,
            String tagName) {

        NodeList nodes =
                document.getElementsByTagName(
                        tagName
                );

        if (nodes == null
                || nodes.getLength() == 0) {

            return null;
        }

        Node node =
                nodes.item(0);

        if (node == null) {

            return null;
        }

        String value =
                node.getTextContent();

        if (value == null) {

            return null;
        }

        value =
                value.trim();

        return value.isBlank()
                ? null
                : value;
    }

    /**
     * Parses an Exotel URL-encoded callback body.
     *
     * @param payload callback payload
     * @return callback parameters
     */
    private Map<String, String> parseCallbackPayload(
            String payload) {

        Map<String, String> parameters =
                new HashMap<>();

        if (payload == null
                || payload.isBlank()) {

            log.warn(
                    "Received empty Exotel webhook payload."
            );

            return parameters;
        }

        String[] pairs =
                payload.split("&");

        for (String pair : pairs) {

            if (pair == null
                    || pair.isBlank()) {

                continue;
            }

            String[] keyValue =
                    pair.split(
                            "=",
                            2
                    );

            String key =
                    URLDecoder.decode(
                            keyValue[0],
                            StandardCharsets.UTF_8
                    );

            String value =
                    keyValue.length > 1
                            ? URLDecoder.decode(
                            keyValue[1],
                            StandardCharsets.UTF_8
                    )
                            : "";

            parameters.put(
                    key,
                    value
            );
        }

        log.debug(
                "Exotel webhook parameters parsed. "
                        + "parameterCount={}",
                parameters.size()
        );

        return parameters;
    }

    /**
     * Resolves the normalized platform event from an Exotel status.
     *
     * @param status Exotel provider status
     * @return normalized platform event
     */
    private String resolveEvent(
            String status) {

        if (status == null || status.isBlank()) {

            log.warn(
                    "Exotel webhook received without call status."
            );

            return null;
        }

        String normalizedStatus =
                status.trim()
                        .toLowerCase(
                                Locale.ROOT
                        );

        String event =
                switch (normalizedStatus) {

                    case "initiated",
                         "queued" ->
                            TelephonyConstants.EVENT_CALL_INITIATED;

                    case "ringing" ->
                            TelephonyConstants.EVENT_CALL_RINGING;

                    case "in-progress",
                         "in_progress",
                         "answered",
                         "connected" ->
                            TelephonyConstants.EVENT_CALL_ANSWERED;

                    case "completed" ->
                            TelephonyConstants.EVENT_CALL_COMPLETED;

                    case "failed" ->
                            TelephonyConstants.EVENT_CALL_FAILED;

                    case "busy" ->
                            TelephonyConstants.EVENT_CALL_BUSY;

                    case "no-answer",
                         "no_answer" ->
                            TelephonyConstants.EVENT_CALL_NO_ANSWER;

                    case "canceled",
                         "cancelled",
                         "canceled-by-caller",
                         "cancelled-by-caller" ->
                            TelephonyConstants.EVENT_CALL_CANCELLED;

                    case "rejected" ->
                            TelephonyConstants.EVENT_CALL_REJECTED;

                    default -> {

                        log.warn(
                                "Unknown Exotel call status received. status={}",
                                status
                        );

                        yield null;
                    }
                };

        log.debug(
                "Exotel call status mapped. "
                        + "providerStatus={}, normalizedEvent={}",
                status,
                event
        );

        return event;
    }

    /**
     * Parses an Exotel callback timestamp.
     *
     * @param value Exotel timestamp
     * @return UTC timestamp
     */
    private Instant parseTimestamp(
            String value) {

        if (value == null
                || value.isBlank()) {

            return Instant.now();
        }

        try {

            return LocalDateTime.parse(
                    value,
                    EXOTEL_DATE_TIME_FORMATTER
            ).atZone(
                    java.time.ZoneId.of("Asia/Kolkata")
            ).toInstant();

        } catch (Exception exception) {

            log.warn(
                    "Unable to parse Exotel callback timestamp. "
                            + "value={}",
                    value,
                    exception
            );

            return Instant.now();
        }
    }

    /**
     * Returns the first non-blank value.
     *
     * @param values candidate values
     * @return first non-blank value
     */
    private String firstNonBlank(
            String... values) {

        for (String value : values) {

            if (value != null
                    && !value.isBlank()) {

                return value;
            }
        }

        return null;
    }

    /**
     * Returns phone numbers currently owned by the Exotel account.
     *
     * @return list of Exotel-owned phone numbers
     */
    @Override
    public List<NumberResponseDto> getOwnedNumbers() {

        validateNumberApiConfiguration();

        String path =
                exotelProperties
                        .getIncomingPhoneNumbersPath()
                        .replace(
                                "{accountSid}",
                                exotelProperties.getAccountSid()
                        );

        String requestUrl =
                exotelProperties.getCcmBaseUrl() + path;

        log.info(
                "Fetching owned Exotel phone numbers. requestUrl={}",
                requestUrl
        );

        try {

            String response =
                    exotelRestClient
                            .get()
                            .uri(requestUrl)
                            .headers(
                                    headers ->
                                            headers.setBasicAuth(
                                                    exotelProperties.getApiKey(),
                                                    exotelProperties.getApiToken()
                                            )
                            )
                            .retrieve()
                            .body(String.class);

            return parsePhoneNumbers(
                    response
            );

        } catch (RestClientResponseException exception) {

            log.error(
                    "Exotel owned-number request failed. "
                            + "requestUrl={}, httpStatus={}",
                    requestUrl,
                    exception.getStatusCode().value(),
                    exception
            );

            throw new IllegalStateException(
                    "Unable to fetch phone numbers from Exotel.",
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Failed to fetch owned Exotel phone numbers. "
                            + "requestUrl={}",
                    requestUrl,
                    exception
            );

            throw new IllegalStateException(
                    "Unable to fetch phone numbers from Exotel.",
                    exception
            );
        }
    }

    /**
     * Validates Exotel number API configuration.
     */
    private void validateNumberApiConfiguration() {

        if (exotelProperties.getBaseUrl() == null
                || exotelProperties.getBaseUrl().isBlank()) {

            throw new IllegalStateException(
                    "Exotel base URL is not configured."
            );
        }

        if (exotelProperties.getIncomingPhoneNumbersPath() == null
                || exotelProperties
                .getIncomingPhoneNumbersPath()
                .isBlank()) {

            throw new IllegalStateException(
                    "Exotel incoming phone numbers path "
                            + "is not configured."
            );
        }

        if (exotelProperties.getAccountSid() == null
                || exotelProperties.getAccountSid().isBlank()) {

            throw new IllegalStateException(
                    "Exotel account SID is not configured."
            );
        }
    }

    /**
     * Validates the Exotel number provisioning request.
     *
     * @param request provisioning request
     */
    private void validateProvisionNumberRequest(
            ProvisionNumberRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Number provisioning request must not be null."
            );
        }

        if (request.getPhoneNumber() == null
                || request.getPhoneNumber().isBlank()) {

            throw new IllegalArgumentException(
                    "Phone number is required for provisioning."
            );
        }

        if (exotelProperties.getApiKey() == null
                || exotelProperties.getApiKey().isBlank()
                || exotelProperties.getApiToken() == null
                || exotelProperties.getApiToken().isBlank()) {

            throw new IllegalStateException(
                    "Exotel API credentials are not configured."
            );
        }
    }

    /**
     * Parses the response returned by the Exotel
     * IncomingPhoneNumbers API.
     *
     * @param response raw Exotel response
     * @return normalized provisioned number response
     */
    private NumberResponseDto parseProvisionedPhoneNumber(
            String response) {

        if (response == null
                || response.isBlank()) {

            throw new IllegalStateException(
                    "Exotel returned an empty provisioning response."
            );
        }

        try {

            JsonNode rootNode =
                    objectMapper.readTree(
                            response
                    );

            /*
             * Exotel provisioning response contains the
             * number details at the root level.
             */
            JsonNode numberNode =
                    rootNode.has("incoming_phone_number")
                            ? rootNode.path(
                            "incoming_phone_number"
                    )
                            : rootNode;

            String providerNumberId =
                    numberNode
                            .path("sid")
                            .asText(null);

            String phoneNumber =
                    numberNode
                            .path("phone_number")
                            .asText(null);

            String numberType =
                    numberNode
                            .path("number_type")
                            .asText(null);

            if (phoneNumber == null
                    || phoneNumber.isBlank()) {

                throw new IllegalStateException(
                        "Exotel provisioning response "
                                + "does not contain a phone number."
                );
            }

            return NumberResponseDto
                    .builder()
                    .provider(getProviderCode())
                    .e164Number(phoneNumber)
                    .type(numberType)
                    .status("PROVISIONED")
                    .providerNumberId(providerNumberId)
                    .build();

        } catch (IllegalStateException exception) {

            throw exception;

        } catch (Exception exception) {

            log.error(
                    "Failed to parse Exotel provisioning response.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse Exotel number provisioning response.",
                    exception
            );
        }
    }

    /**
     * Validates an Exotel hangup request.
     *
     * @param request hangup request
     */
    private void validateHangupRequest(
            HangupCallRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Hangup request must not be null."
            );
        }

        if (request.getProviderCallId() == null
                || request.getProviderCallId().isBlank()) {

            throw new IllegalArgumentException(
                    "Provider call ID is required for hangup."
            );
        }
    }

    /**
     * Validates Exotel configuration required for call hangup.
     */
    private void validateHangupApiConfiguration() {

        if (exotelProperties.getBaseUrl() == null
                || exotelProperties.getBaseUrl().isBlank()) {

            throw new IllegalStateException(
                    "Exotel base URL is not configured."
            );
        }

        if (exotelProperties.getAccountSid() == null
                || exotelProperties.getAccountSid().isBlank()) {

            throw new IllegalStateException(
                    "Exotel account SID is not configured."
            );
        }

        if (exotelProperties.getApiKey() == null
                || exotelProperties.getApiKey().isBlank()
                || exotelProperties.getApiToken() == null
                || exotelProperties.getApiToken().isBlank()) {

            throw new IllegalStateException(
                    "Exotel API credentials are not configured."
            );
        }

        if (exotelProperties.getCallLegsPath() == null
                || exotelProperties
                .getCallLegsPath()
                .isBlank()) {

            throw new IllegalStateException(
                    "Exotel call legs path is not configured."
            );
        }

        if (exotelProperties.getCallLegPath() == null
                || exotelProperties
                .getCallLegPath()
                .isBlank()) {

            throw new IllegalStateException(
                    "Exotel call leg action path is not configured."
            );
        }
    }


    /**
     * Retrieves the active leg identifiers for an Exotel call.
     *
     * @param callSid Exotel CallSid
     * @return active leg identifiers
     */
//    private List<String> getActiveLegSids(
//            String callSid) {
//
//        String path =
//                exotelProperties
//                        .getActiveCallLegsPath()
//                        .replace(
//                                "{accountSid}",
//                                exotelProperties.getAccountSid()
//                        )
//                        .replace(
//                                "{callSid}",
//                                callSid
//                        );
//
//        String requestUrl =
//                exotelProperties.getBaseUrl() + path;
//
//        log.info(
//                "Fetching active Exotel call legs. "
//                        + "callId={}",
//                callSid
//        );
//
//        try {
//
//            String response =
//                    exotelRestClient
//                            .get()
//                            .uri(requestUrl)
//                            .headers(
//                                    headers ->
//                                            headers.setBasicAuth(
//                                                    exotelProperties.getApiKey(),
//                                                    exotelProperties.getApiToken()
//                                            )
//                            )
//                            .retrieve()
//                            .body(String.class);
//
//            return parseActiveLegSids(
//                    response
//            );
//
//        } catch (RestClientResponseException exception) {
//
//            String exotelError =
//                    parseExotelErrorResponse(
//                            exception.getResponseBodyAsString()
//                    );
//
//            log.error(
//                    "Unable to retrieve active Exotel call legs. "
//                            + "callId={}, httpStatus={}, error={}",
//                    callSid,
//                    exception.getStatusCode().value(),
//                    exotelError
//            );
//
//            throw new IllegalStateException(
//                    "Unable to retrieve active Exotel call legs. "
//                            + exotelError,
//                    exception
//            );
//
//        } catch (Exception exception) {
//
//            log.error(
//                    "Unexpected error while retrieving active "
//                            + "Exotel call legs. callId={}",
//                    callSid,
//                    exception
//            );
//
//            throw new IllegalStateException(
//                    "Unable to retrieve active Exotel call legs.",
//                    exception
//            );
//        }
//    }
//
//
//    /**
//     * Parses active leg identifiers from the Exotel response.
//     *
//     * @param response raw Exotel active-legs response
//     * @return active leg identifiers
//     */
//    private List<String> parseActiveLegSids(
//            String response) {
//
//        if (response == null
//                || response.isBlank()) {
//
//            return List.of();
//        }
//
//        try {
//
//            JsonNode rootNode =
//                    objectMapper.readTree(
//                            response
//                    );
//
//            JsonNode legsNode =
//                    rootNode.path("Legs");
//
//            if (!legsNode.isArray()) {
//
//                /*
//                 * Support lowercase response variants as well.
//                 */
//                legsNode =
//                        rootNode.path("legs");
//            }
//
//            if (!legsNode.isArray()) {
//
//                log.warn(
//                        "Exotel active-legs response does not "
//                                + "contain a Legs array."
//                );
//
//                return List.of();
//            }
//
//            List<String> legSids =
//                    new ArrayList<>();
//
//            for (JsonNode legNode : legsNode) {
//
//                String legSid =
//                        legNode
//                                .path("Sid")
//                                .asText(null);
//
//                if (legSid == null
//                        || legSid.isBlank()) {
//
//                    legSid =
//                            legNode
//                                    .path("sid")
//                                    .asText(null);
//                }
//
//                if (legSid != null
//                        && !legSid.isBlank()) {
//
//                    legSids.add(
//                            legSid
//                    );
//                }
//            }
//
//            return legSids;
//
//        } catch (Exception exception) {
//
//            log.error(
//                    "Failed to parse Exotel active-legs response.",
//                    exception
//            );
//
//            throw new IllegalStateException(
//                    "Unable to parse Exotel active call legs.",
//                    exception
//            );
//        }
//    }

    /**
     * Retrieves all leg identifiers for an Exotel call.
     *
     * <p>
     * This method intentionally uses the regular Legs API instead
     * of the ActiveLegs API because ActiveLegs may not be enabled
     * for every Exotel account.
     * </p>
     *
     * @param callSid Exotel CallSid
     * @return list of Exotel leg SIDs
     */
    private List<String> getCallLegSids(
            String callSid) {

        String path =
                exotelProperties
                        .getCallLegsPath()
                        .replace(
                                "{accountSid}",
                                exotelProperties.getAccountSid()
                        )
                        .replace(
                                "{callSid}",
                                callSid
                        );

        String requestUrl =
                exotelProperties.getCcmBaseUrl() + path;

        log.info(
                "Fetching Exotel call legs. callId={}",
                callSid
        );

        try {

            String response =
                    exotelRestClient
                            .get()
                            .uri(requestUrl)
                            .headers(
                                    headers ->
                                            headers.setBasicAuth(
                                                    exotelProperties.getApiKey(),
                                                    exotelProperties.getApiToken()
                                            )
                            )
                            .retrieve()
                            .body(String.class);

            return parseCallLegSids(
                    response
            );

        } catch (RestClientResponseException exception) {

            if (exception.getStatusCode().value() == 404) {

                log.info(
                        "Exotel call or call legs no longer exist. " +
                                "Treating as already ended. callId={}",
                        callSid
                );

                return Collections.emptyList();
            }

            String exotelError =
                    parseExotelErrorResponse(
                            exception.getResponseBodyAsString()
                    );

            log.error(
                    "Unable to retrieve Exotel call legs. " +
                            "callId={}, httpStatus={}, error={}",
                    callSid,
                    exception.getStatusCode().value(),
                    exotelError
            );

            throw new IllegalStateException(
                    "Unable to retrieve Exotel call legs. " +
                            exotelError,
                    exception
            );
        }catch (Exception exception) {

            log.error(
                    "Unexpected error while retrieving "
                            + "Exotel call legs. callId={}",
                    callSid,
                    exception
            );

            throw new IllegalStateException(
                    "Unable to retrieve Exotel call legs.",
                    exception
            );
        }
    }

    /**
     * Parses leg identifiers from the Exotel Legs API response.
     *
     * @param response raw Exotel legs response
     * @return list of leg SIDs
     */
    private List<String> parseCallLegSids(
            String response) {

        if (response == null
                || response.isBlank()) {

            return List.of();
        }

        try {

            JsonNode rootNode =
                    objectMapper.readTree(
                            response
                    );

            JsonNode legsNode =
                    rootNode.path("legs");

            if (!legsNode.isArray()) {

                legsNode =
                        rootNode.path("Legs");
            }

            if (!legsNode.isArray()) {

                /*
                 * Some responses may wrap the legs
                 * inside another object.
                 */
                JsonNode nestedNode =
                        rootNode.path("response");

                if (nestedNode.isObject()) {

                    legsNode =
                            nestedNode.path("legs");
                }
            }

            if (!legsNode.isArray()) {

                log.warn(
                        "Exotel legs response does not "
                                + "contain a legs array."
                );

                return List.of();
            }

            List<String> legSids =
                    new ArrayList<>();

            for (JsonNode legNode : legsNode) {

                String legSid =
                        firstNonBlank(
                                legNode
                                        .path("sid")
                                        .asText(null),

                                legNode
                                        .path("Sid")
                                        .asText(null),

                                legNode
                                        .path("legsid")
                                        .asText(null),

                                legNode
                                        .path("LegSid")
                                        .asText(null)
                        );

                if (legSid != null
                        && !legSid.isBlank()) {

                    legSids.add(
                            legSid
                    );
                }
            }

            log.info(
                    "Exotel call legs retrieved. "
                            + "totalLegs={}",
                    legSids.size()
            );

            return legSids;

        } catch (Exception exception) {

            log.error(
                    "Failed to parse Exotel call legs response.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse Exotel call legs.",
                    exception
            );
        }
    }

    /**
     * Sends the hangup action to an individual Exotel call leg.
     *
     * @param callSid Exotel CallSid
     * @param legSid Exotel leg SID
     */
    private void hangupExotelLeg(
            String callSid,
            String legSid) {

        String path =
                exotelProperties
                        .getCallLegPath()
                        .replace(
                                "{accountSid}",
                                exotelProperties.getAccountSid()
                        )
                        .replace(
                                "{callSid}",
                                callSid
                        )
                        .replace(
                                "{legSid}",
                                legSid
                        );

        String requestUrl =
                exotelProperties.getBaseUrl() + path;

        MultiValueMap<String, String> formData =
                new LinkedMultiValueMap<>();

        formData.add(
                FIELD_ACTION,
                ACTION_HANGUP
        );

        log.info(
                "Sending Exotel leg hangup request. "
                        + "callId={}, legId={}",
                callSid,
                legSid
        );

        try {

            exotelRestClient
                    .put()
                    .uri(requestUrl)
                    .headers(
                            headers ->
                                    headers.setBasicAuth(
                                            exotelProperties.getApiKey(),
                                            exotelProperties.getApiToken()
                                    )
                    )
                    .contentType(
                            MediaType.APPLICATION_FORM_URLENCODED
                    )
                    .body(formData)
                    .retrieve()
                    .toBodilessEntity();

        } catch (RestClientResponseException exception) {

            String exotelError =
                    parseExotelErrorResponse(
                            exception.getResponseBodyAsString()
                    );

            throw new IllegalStateException(
                    "Exotel leg hangup failed. "
                            + exotelError,
                    exception
            );
        }
    }



    /**
     * Returns phone numbers available for provisioning from Exotel.
     *
     * @param request provisioning criteria
     * @return available phone numbers
     */
    /**
     * Retrieves phone numbers currently available from Exotel.
     *
     * <p>
     * The incoming request uses platform-level search criteria.
     * Exotel-specific request parameters are created only inside
     * this provider implementation.
     * </p>
     *
     * @param request provider-independent number search criteria
     * @return list of normalized available phone numbers
     */
    @Override
    public List<NumberResponseDto> getAvailableNumbers(
            NumberSearchRequestDto request) {

        validateAvailableNumberRequest(request);
        validateNumberApiConfiguration();

        String path =
                exotelProperties
                        .getAvailablePhoneNumbersPath()
                        .replace(
                                "{accountSid}",
                                exotelProperties.getAccountSid()
                        )
                        .replace(
                                "{countryCode}",
                                request.getCountryCode()
                        )
                        .replace(
                                "{numberType}",
                                mapExotelNumberType(
                                        request.getNumberType()
                                )
                        );

        UriComponentsBuilder uriBuilder =
                UriComponentsBuilder
                        .fromUriString(
                                exotelProperties.getBaseUrl()
                                        + path
                        );

        if (request.getRegion() != null
                && !request.getRegion().isBlank()) {

            uriBuilder.queryParam(
                    "InRegion",
                    request.getRegion()
            );
        }

        if (request.getSearchPattern() != null
                && !request.getSearchPattern().isBlank()) {

            uriBuilder.queryParam(
                    "Contains",
                    request.getSearchPattern()
            );
        }

        if (request.getSmsEnabled() != null) {

            uriBuilder.queryParam(
                    "IncomingSMS",
                    request.getSmsEnabled()
            );
        }

        String requestUri =
                uriBuilder
                        .build()
                        .encode()
                        .toUriString();

        log.info(
                "Fetching available Exotel phone numbers. "
                        + "countryCode={}, region={}, numberType={}",
                request.getCountryCode(),
                request.getRegion(),
                request.getNumberType()
        );

        try {

            String response =
                    exotelRestClient
                            .get()
                            .uri(requestUri)
                            .headers(
                                    headers ->
                                            headers.setBasicAuth(
                                                    exotelProperties.getApiKey(),
                                                    exotelProperties.getApiToken()
                                            )
                            )
                            .retrieve()
                            .body(String.class);

            return parseAvailablePhoneNumbers(
                    response
            );

        } catch (RestClientResponseException exception) {

            log.error(
                    "Exotel available-number request failed. "
                            + "httpStatus={}",
                    exception.getStatusCode().value(),
                    exception
            );

            throw new IllegalStateException(
                    "Unable to fetch available phone numbers from Exotel.",
                    exception
            );

        } catch (Exception exception) {

            log.error(
                    "Failed to fetch available Exotel phone numbers.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to fetch available phone numbers from Exotel.",
                    exception
            );
        }
    }

    /**
     * Parses the Exotel incoming phone numbers response.
     *
     * @param response raw JSON response returned by Exotel
     * @return list of normalized phone number responses
     */
    private List<NumberResponseDto> parsePhoneNumbers(
            String response) {

        if (response == null
                || response.isBlank()) {

            log.warn(
                    "Exotel phone-number response is empty."
            );

            return List.of();
        }

        try {

            JsonNode rootNode =
                    objectMapper.readTree(
                            response
                    );

            JsonNode phoneNumbersNode =
                    rootNode.path(
                            "incoming_phone_numbers"
                    );

            if (!phoneNumbersNode.isArray()) {

                log.warn(
                        "Exotel response does not contain "
                                + "incoming_phone_numbers array."
                );

                return List.of();
            }

            List<NumberResponseDto> phoneNumbers =
                    new ArrayList<>();

            for (JsonNode phoneNumberNode :
                    phoneNumbersNode) {

                NumberResponseDto numberResponse =
                        new NumberResponseDto();

                numberResponse.setProvider(
                        getProviderCode()
                );

                numberResponse.setProviderNumberId(
                        phoneNumberNode
                                .path("sid")
                                .asText(null)
                );

                numberResponse.setE164Number(
                        phoneNumberNode
                                .path("phone_number")
                                .asText(null)
                );

                numberResponse.setType(
                        phoneNumberNode
                                .path("number_type")
                                .asText(null)
                );

                /*
                 * Exotel does not provide a dedicated status
                 * field in the incoming phone-number response.
                 */
                numberResponse.setStatus(
                        null
                );

                phoneNumbers.add(
                        numberResponse
                );
            }

            log.info(
                    "Parsed {} owned Exotel phone numbers.",
                    phoneNumbers.size()
            );

            return phoneNumbers;

        } catch (Exception exception) {

            log.error(
                    "Failed to parse Exotel phone numbers response.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse phone numbers received from Exotel.",
                    exception
            );
        }
    }

    /**
     * Validates the available-number search request.
     *
     * @param request number search request
     */
    private void validateAvailableNumberRequest(
            NumberSearchRequestDto request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Number search request must not be null."
            );
        }

        if (request.getCountryCode() == null
                || request.getCountryCode().isBlank()) {

            throw new IllegalArgumentException(
                    "Country code is required."
            );
        }

        if (request.getNumberType() == null
                || request.getNumberType().isBlank()) {

            throw new IllegalArgumentException(
                    "Number type is required."
            );
        }
    }

    /**
     * Maps the platform-level number type to the
     * corresponding Exotel number type.
     *
     * @param numberType platform-level number type
     * @return Exotel number type
     */
    private String mapExotelNumberType(
            String numberType) {

        String normalizedType =
                numberType
                        .trim()
                        .toUpperCase(Locale.ROOT)
                        .replace("-", "")
                        .replace("_", "")
                        .replace(" ", "");

        return switch (normalizedType) {

            case "LANDLINE" ->
                    "Landline";

            case "MOBILE" ->
                    "Mobile";

            case "TOLLFREE" ->
                    "TollFree";

            default -> throw new IllegalArgumentException(
                    "Unsupported number type: "
                            + numberType
            );
        };
    }

    /**
     * Parses the Exotel available phone numbers response.
     *
     * @param response raw JSON response returned by Exotel
     * @return normalized available phone numbers
     */
    private List<NumberResponseDto> parseAvailablePhoneNumbers(
            String response) {

        if (response == null
                || response.isBlank()) {

            log.warn(
                    "Exotel available phone-number response is empty."
            );

            return List.of();
        }

        try {

            JsonNode rootNode =
                    objectMapper.readTree(
                            response
                    );

            JsonNode phoneNumbersNode =
                    rootNode.path(
                            "available_phone_numbers"
                    );

            if (!phoneNumbersNode.isArray()) {

                /*
                 * Some provider responses can return the
                 * collection directly as an array.
                 */
                if (rootNode.isArray()) {
                    phoneNumbersNode = rootNode;
                } else {

                    log.warn(
                            "Exotel response does not contain "
                                    + "available_phone_numbers array."
                    );

                    return List.of();
                }
            }

            List<NumberResponseDto> phoneNumbers =
                    new ArrayList<>();

            for (JsonNode phoneNumberNode :
                    phoneNumbersNode) {

                NumberResponseDto numberResponse =
                        new NumberResponseDto();

                numberResponse.setProvider(
                        getProviderCode()
                );

                numberResponse.setE164Number(
                        phoneNumberNode
                                .path("phone_number")
                                .asText(null)
                );

                numberResponse.setType(
                        phoneNumberNode
                                .path("number_type")
                                .asText(null)
                );

                numberResponse.setStatus(
                        "AVAILABLE"
                );

                /*
                 * The available-number response does not
                 * provide an Exotel IncomingPhoneNumber SID.
                 * The SID is available after purchase.
                 */
                numberResponse.setProviderNumberId(
                        phoneNumberNode
                                .path("sid")
                                .asText(null)
                );

                phoneNumbers.add(
                        numberResponse
                );
            }

            log.info(
                    "Parsed {} available Exotel phone numbers.",
                    phoneNumbers.size()
            );

            return phoneNumbers;

        } catch (Exception exception) {

            log.error(
                    "Failed to parse Exotel available "
                            + "phone numbers response.",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to parse available phone numbers "
                            + "received from Exotel.",
                    exception
            );
        }
    }

    private Integer parseRecordingDuration(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException exception) {
            log.warn(
                    "Unable to parse Exotel RecordingDuration. value={}",
                    value
            );
            return null;
        }
    }

    private boolean isTerminalProviderEvent(String event) {

        if (event == null || event.isBlank()) {
            return false;
        }

        return switch (event.trim().toUpperCase(Locale.ROOT)) {
            case "COMPLETED",
                 "ENDED",
                 "FAILED",
                 "BUSY",
                 "NO_ANSWER",
                 "CANCELLED",
                 "CANCELED",
                 "REJECTED" -> true;

            default -> false;
        };
    }
}