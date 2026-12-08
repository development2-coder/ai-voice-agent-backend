package com.infinitio.aivoiceplatform.tts.dto.runtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Represents a runtime text-to-speech synthesis request.
 *
 * <p>
 * The request contains the call context, target language, selected
 * Sarvam speaker, text to be synthesized, and optional speech parameters.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TtsSynthesisRequest {

    /**
     * Unique call identifier.
     */
    private String callId;

    /**
     * Provider selected by the runtime resolver.
     */
    private String provider;

    /**
     * Model selected by the runtime resolver.
     */
    private String model;

    /**
     * Target language code.
     *
     * <p>
     * Example: en-IN, hi-IN, mr-IN.
     * </p>
     */
    private String language;

    /**
     * Sarvam speaker selected by the frontend.
     *
     * <p>
     * Example: shubh, ratan, aditya, priya, ishita, ritu.
     * </p>
     */
    private String speaker;

    /**
     * ElevenLabs voice identifier.
     *
     * <p>
     * This is separate from the Sarvam speaker name.
     * Sarvam uses values such as "shubh" or "priya",
     * whereas ElevenLabs requires a unique voice ID.
     * </p>
     *
     * <p>
     * If this value is not provided, the provider uses
     * ELEVENLABS_DEFAULT_VOICE_ID from the environment.
     * </p>
     */
    private String voiceId;

    /**
     * Text to be converted into speech.
     */
    private String text;

    /**
     * Speech pace.
     *
     * <p>
     * When not supplied, the configured/default provider value
     * will be used.
     * </p>
     */
    private Double pace;

    /**
     * Requested speech sample rate in Hz.
     *
     * <p>
     * When not supplied, the configured/default provider value
     * will be used.
     * </p>
     */
    private Integer speechSampleRate;

    /**
     * Indicates whether this is the final response for the current
     * conversation turn.
     */
    private boolean finalResponse;

    /**
     * ElevenLabs voice stability (0.0 to 1.0).
     */
    private Double stability;

    /**
     * ElevenLabs similarity boost (0.0 to 1.0).
     */
    private Double similarityBoost;

    /**
     * ElevenLabs style exaggeration (0.0 to 1.0).
     */
    private Double style;

    /**
     * ElevenLabs speech speed.
     */
    private Double speed;

    /**
     * ElevenLabs speaker boost.
     */
    private Boolean speakerBoost;
}