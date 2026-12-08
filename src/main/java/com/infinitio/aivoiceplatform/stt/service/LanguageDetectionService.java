package com.infinitio.aivoiceplatform.stt.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class LanguageDetectionService {

    private static final double MIN_CONFIDENCE = 0.80;

    private static final double SAME_SCRIPT_CONFIDENCE = 0.90;

    private static final int REQUIRED_CONFIRMATIONS = 2;

    private final LanguageDetectionValidator validator;

    private final ConcurrentMap<String, LanguageState> states =
            new ConcurrentHashMap<>();

    /**
     * Initializes language state for one call.
     */
    public void initialize(
            String callId,
            String defaultLanguage) {

        if (callId == null || callId.isBlank()) {
            return;
        }

        states.put(
                callId,
                new LanguageState(defaultLanguage)
        );
    }

    /**
     * Resolves the accepted language for the current call.
     */
    public String resolveAcceptedLanguage(
            String callId,
            String detectedLanguage,
            String transcript,
            Double confidence) {

        if (callId == null || callId.isBlank()) {
            return detectedLanguage;
        }

        LanguageState state =
                states.computeIfAbsent(
                        callId,
                        id -> new LanguageState(null)
                );

        synchronized (state) {

            if (detectedLanguage == null
                    || detectedLanguage.isBlank()
                    || "auto".equalsIgnoreCase(detectedLanguage)) {

                return state.acceptedLanguage;
            }

            String detected =
                    detectedLanguage.trim();

            /*
             * Reject language/script mismatch.
             */
            if (!validator.isScriptCompatible(
                    detected,
                    transcript
            )) {

                log.warn(
                        "Rejected STT language due to script mismatch. " +
                                "callId={}, detectedLanguage={}, " +
                                "acceptedLanguage={}, transcript={}",
                        callId,
                        detected,
                        state.acceptedLanguage,
                        transcript
                );

                resetCandidate(state);

                return state.acceptedLanguage;
            }

            /*
             * Confidence must be available and sufficient.
             */
            if (confidence == null
                    || confidence < MIN_CONFIDENCE) {

                log.info(
                        "Language detection confidence insufficient. " +
                                "callId={}, detectedLanguage={}, " +
                                "confidence={}, acceptedLanguage={}",
                        callId,
                        detected,
                        confidence,
                        state.acceptedLanguage
                );

                resetCandidate(state);

                return state.acceptedLanguage;
            }

            /*
             * First accepted detection.
             */
            if (state.acceptedLanguage == null
                    || state.acceptedLanguage.isBlank()) {

                state.acceptedLanguage = detected;

                resetCandidate(state);

                return detected;
            }

            /*
             * Same language as already accepted.
             */
            if (state.acceptedLanguage.equalsIgnoreCase(detected)) {

                resetCandidate(state);

                return state.acceptedLanguage;
            }

            /*
             * Hindi/Marathi share Devanagari.
             * Romanized Hindi/English can also be ambiguous.
             */
            boolean needsConfirmation =
                    requiresRepeatedConfirmation(
                            state.acceptedLanguage,
                            detected
                    );

            if (needsConfirmation) {

                if (confidence < SAME_SCRIPT_CONFIDENCE) {

                    resetCandidate(state);

                    return state.acceptedLanguage;
                }

                if (detected.equalsIgnoreCase(
                        state.candidateLanguage)) {

                    state.candidateCount++;

                } else {

                    state.candidateLanguage = detected;
                    state.candidateCount = 1;
                }

                if (state.candidateCount < REQUIRED_CONFIRMATIONS) {

                    log.info(
                            "Waiting for language confirmation. " +
                                    "callId={}, candidateLanguage={}, " +
                                    "candidateCount={}, acceptedLanguage={}",
                            callId,
                            detected,
                            state.candidateCount,
                            state.acceptedLanguage
                    );

                    return state.acceptedLanguage;
                }
            }

            /*
             * Accept the new language.
             */
            String previousLanguage =
                    state.acceptedLanguage;

            state.acceptedLanguage = detected;

            resetCandidate(state);

            log.info(
                    "Conversation language switched. " +
                            "callId={}, previousLanguage={}, " +
                            "newLanguage={}, confidence={}",
                    callId,
                    previousLanguage,
                    detected,
                    confidence
            );

            return state.acceptedLanguage;
        }
    }

    private boolean requiresRepeatedConfirmation(
            String current,
            String detected) {

        boolean currentDevanagari =
                isDevanagariLanguage(current);

        boolean detectedDevanagari =
                isDevanagariLanguage(detected);

        boolean currentEnglish =
                current.toLowerCase().startsWith("en");

        boolean detectedEnglish =
                detected.toLowerCase().startsWith("en");

        return (currentDevanagari && detectedDevanagari)
                || (currentDevanagari && detectedEnglish)
                || (currentEnglish && detectedDevanagari);
    }

    private boolean isDevanagariLanguage(String language) {

        return language.equalsIgnoreCase("hi-IN")
                || language.equalsIgnoreCase("mr-IN");
    }

    private void resetCandidate(LanguageState state) {

        state.candidateLanguage = null;
        state.candidateCount = 0;
    }

    /**
     * Removes state when the call ends.
     */
    public void remove(String callId) {

        if (callId != null) {
            states.remove(callId);
        }
    }

    private static class LanguageState {

        private String acceptedLanguage;

        private String candidateLanguage;

        private int candidateCount;

        private LanguageState(String defaultLanguage) {
            this.acceptedLanguage = defaultLanguage;
        }
    }
}