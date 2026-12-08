
package com.infinitio.aivoiceplatform.aiprovider.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Central configuration for AI providers.
 *
 * Loads provider API keys, base URLs and timeouts
 * from application.properties, which reads values
 * from the application's .env file.
 *
 * Never log this configuration object because it
 * contains sensitive API credentials.
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "ai.providers")
public class AiProviderProperties {

    private ProviderConfig sarvam = new ProviderConfig();

    private ProviderConfig elevenlabs = new ProviderConfig();

    private ProviderConfig openai = new ProviderConfig();

    @Getter
    @Setter
    public static class ProviderConfig {

        private String apiKey;

        private String baseUrl;

        private Integer timeout;

        /**
         * Default voice ID used by providers that require a voice identifier.
         * Currently used by ElevenLabs TTS.
         */
        private String defaultVoiceId;

        /**
         * Provider-specific audio output format.
         * For ElevenLabs telephony output, use ulaw_8000.
         */
        private String outputFormat;


        /**
         * Default model used for batch speech-to-text.
         */
        private String sttModel;

        /**
         * Default model used for realtime speech-to-text.
         */
        private String sttRealtimeModel;

        /**
         * Audio format sent to the realtime STT API.
         */
        private String sttAudioFormat;

        /**
         * Realtime speech segmentation strategy.
         */
        private String sttCommitStrategy;

        /**
         * Optional language code. Blank means automatic detection.
         */
        private String sttLanguageCode;

        /**
         * Enables multilingual transcription where supported.
         */
        private Boolean sttMultilangMode;


        // Provider connection settings
        private String websocketUrl;
        private Integer connectionTimeout;
        private Integer responseTimeout;

        // LLM settings
        private String defaultModel;

        // TTS settings
        private String ttsModel;

    }
}
