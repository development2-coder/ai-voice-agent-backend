package com.infinitio.aivoiceplatform.stt.service;

import org.springframework.stereotype.Component;

@Component
public class LanguageDetectionValidator {

    private static final int MIN_INDIC_LETTERS = 2;

    private static final double MIN_SCRIPT_RATIO = 0.60;

    public boolean isScriptCompatible(
            String language,
            String transcript) {

        if (language == null
                || language.isBlank()
                || transcript == null
                || transcript.isBlank()) {

            return false;
        }

        String normalizedLanguage =
                language.trim().toLowerCase();

        int expectedLetters = 0;
        int totalIndicLetters = 0;

        for (int offset = 0;
             offset < transcript.length();) {

            int cp = transcript.codePointAt(offset);

            offset += Character.charCount(cp);

            if (!Character.isLetter(cp)) {
                continue;
            }

            int script = getIndicScript(cp);

            if (script == 0) {
                continue;
            }

            totalIndicLetters++;

            if (matchesLanguageScript(
                    normalizedLanguage,
                    script
            )) {
                expectedLetters++;
            }
        }

        /*
         * Romanized or Latin-only speech is ambiguous.
         * Do not reject it using script validation alone.
         */
        if (totalIndicLetters < MIN_INDIC_LETTERS) {
            return true;
        }

        /*
         * A detected language should match the majority
         * of Indic-script letters in the transcript.
         */
        double ratio =
                (double) expectedLetters
                        / totalIndicLetters;

        return ratio >= MIN_SCRIPT_RATIO;
    }

    private boolean matchesLanguageScript(
            String language,
            int script) {

        switch (language) {

            case "bn-in":
                return script == 1;

            case "hi-in":
            case "mr-in":
                return script == 2;

            case "pa-in":
                return script == 3;

            case "gu-in":
                return script == 4;

            case "or-in":
                return script == 5;

            case "ta-in":
                return script == 6;

            case "te-in":
                return script == 7;

            case "kn-in":
                return script == 8;

            case "ml-in":
                return script == 9;

            default:
                return false;
        }
    }

    private int getIndicScript(int cp) {

        if (cp >= 0x0980 && cp <= 0x09FF) return 1;

        if (cp >= 0x0900 && cp <= 0x097F) return 2;

        if (cp >= 0x0A00 && cp <= 0x0A7F) return 3;

        if (cp >= 0x0A80 && cp <= 0x0AFF) return 4;

        if (cp >= 0x0B00 && cp <= 0x0B7F) return 5;

        if (cp >= 0x0B80 && cp <= 0x0BFF) return 6;

        if (cp >= 0x0C00 && cp <= 0x0C7F) return 7;

        if (cp >= 0x0C80 && cp <= 0x0CFF) return 8;

        if (cp >= 0x0D00 && cp <= 0x0D7F) return 9;

        return 0;
    }
}