package com.infinitio.aivoiceplatform.flow.constant;

/**
 * Internal keys used by the Flow execution runtime.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
public final class FlowExecutionContextKeys {

    private FlowExecutionContextKeys() {
    }

    /**
     * Output port selected by the currently executing node.
     */
    public static final String SELECTED_OUTPUT_PORT =
            "_selectedOutputPort";

    /**
     * Variable used while waiting for user input.
     */
    public static final String WAITING_VARIABLE =
            "_waitingVariable";

    public static final String WAITING_INPUT_FIELDS =
            "_waitingInputFields";

    public static final String WAITING_INPUT_INDEX =
            "_waitingInputIndex";

    public static final String WAITING_INPUT_OBJECT =
            "_waitingInputObject";

    public static final String WAITING_INPUT_VALUES =
            "_waitingInputValues";

    /**
     * Variable used while waiting for an API response.
     */
    public static final String WAITING_API_VARIABLE =
            "_waitingApiVariable";

    /**
     * Variable used while waiting for an AI response.
     */
    public static final String WAITING_AI_VARIABLE =
            "_waitingAiVariable";

    /**
     * API request temporary context.
     */
    public static final String API_REQUEST =
            "_apiRequest";

    /**
     * AI prompt temporary context.
     */
    public static final String AI_PROMPT =
            "_aiPrompt";

    /**
     * Timestamp at which a WAIT node may resume.
     */
    public static final String WAIT_RESUME_AT =
            "_waitResumeAt";

    /**
     * Duration configured for the WAIT node.
     */
    public static final String WAIT_DURATION_SECONDS =
            "_waitDurationSeconds";

    /**
     * Node public ID that initiated the WAIT.
     */
    public static final String WAIT_NODE_PUBLIC_ID =
            "_waitNodePublicId";

    /**
     * Tenant public identifier available to the Flow runtime.
     */
    public static final String TENANT_ID =
            "tenantId";

    /**
     * Agent public identifier available to the Flow runtime.
     */
    public static final String AGENT_ID =
            "agentId";

    /**
     * Flow public identifier available to the Flow runtime.
     */
    public static final String FLOW_PUBLIC_ID =
            "flowPublicId";

    /**
     * Call public identifier available to the Flow runtime.
     */
    public static final String CALL_ID =
            "callId";

    /**
     * Conversation public identifier available to the Flow runtime.
     */
    public static final String CONVERSATION_PUBLIC_ID =
            "conversationPublicId";

    /**
     * Conversation language available to the Flow runtime.
     */
    public static final String LANGUAGE =
            "language";

    /**
     * Language configured on the Agent.
     *
     * <p>
     * This value represents the language selected by the Agent
     * configuration and must remain unchanged during the call.
     * </p>
     */
    public static final String AGENT_LANGUAGE =
            "agentLanguage";

    /**
     * Language detected from the latest customer message.
     *
     * <p>
     * This value represents the customer's current language and
     * may change during the conversation.
     * </p>
     */
    public static final String CURRENT_USER_LANGUAGE =
            "currentUserLanguage";

    /**
     * Language that must be used for the current AI response.
     *
     * <p>
     * For the initial AI response this is the Agent language.
     * After the customer speaks, this is updated to the customer's
     * latest detected language.
     * </p>
     */
    public static final String RESPONSE_LANGUAGE =
            "responseLanguage";

    /**
     * Resolved Agent runtime configuration.
     *
     * <p>
     * This value is populated by the Conversation Orchestrator
     * and must not be supplied by the external telephony provider.
     * </p>
     */
    public static final String RUNTIME_CONFIGURATION =
            "runtimeConfiguration";

    /**
     * Provider-specific call identifier.
     */
    public static final String PROVIDER_CALL_ID =
            "providerCallId";

    /**
     * Telephony provider code.
     */
    public static final String TELEPHONY_PROVIDER =
            "telephonyProvider";

    /**
     * Destination requested by a TRANSFER node.
     */
    public static final String TRANSFER_DESTINATION =
            "transferDestination";

    /**
     * Optional message associated with a TRANSFER node.
     */
    public static final String TRANSFER_MESSAGE =
            "transferMessage";

    /**
     * Text prepared for the next Text-to-Speech node.
     */
    public static final String TTS_TEXT =
            "ttsText";

    /**
     * Latest generated LLM response.
     */
    public static final String LLM_RESPONSE =
            "llmResponse";

    /**
     * Latest generated AI response.
     */
    public static final String AI_RESPONSE =
            "aiResponse";

    /**
     * Latest caller transcript.
     */
    public static final String TRANSCRIPT =
            "transcript";

    /**
     * Conversation messages used by the LLM runtime.
     */
    public static final String CONVERSATION_MESSAGES =
            "conversationMessages";

    /**
     * Indicates whether the customer requested conversation termination.
     */
    public static final String END_CONVERSATION =
            "endConversation";

    public static final String WAITING_INPUT_PROMPT =
            "_waitingInputPrompt";
}