package com.infinitio.aivoiceplatform.common.util;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Generates Admin and Agent codes.
 */
public final class GeneratedCodeUtil {

    private static final String PLATFORM_CODE = "INFI";
    private static final String ID_PREFIX = "000";

    private static final Set<String> IGNORED_WORDS = Set.of(
            "PRIVATE", "LIMITED", "PVT", "LTD",
            "LLP", "INC", "CORPORATION", "CORP",
            "COMPANY", "CO", "OF", "THE", "AND"
    );

    private GeneratedCodeUtil() {
    }

    /**
     * Generates an Admin code from the organization name and ID.
     * Example: KITINFI00012
     */
    public static String generateAdminCode(
            String organizationName,
            Long organizationId) {

        if (organizationId == null) {
            throw new IllegalArgumentException(
                    "Organization ID is required."
            );
        }

        return abbreviate(organizationName)
                + PLATFORM_CODE
                + ID_PREFIX
                + organizationId;
    }

    /**
     * Generates an Agent code from the Admin name and Agent ID.
     * Example: AGNKITINFI0007
     */
    public static String generateAgentCode(
            String adminName,
            Long agentId) {

        if (agentId == null) {
            throw new IllegalArgumentException(
                    "Agent ID is required."
            );
        }

        return "AGN"
                + abbreviate(adminName)
                + PLATFORM_CODE
                + ID_PREFIX
                + agentId;
    }

    /**
     * Generates a temporary unique code before the database ID
     * is available.
     */
    public static String generateTemporaryCode(String prefix) {
        return prefix
                + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 20)
                .toUpperCase();
    }

    /**
     * Converts meaningful words into their initials.
     * Example: Kolhapur Institute of Technology becomes KIT.
     */
    public static String abbreviate(String name) {

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Name is required to generate a code."
            );
        }

        String normalized = name.trim()
                .replaceAll("([a-z])([A-Z])", "$1 $2")
                .replaceAll("[^a-zA-Z0-9]+", " ")
                .trim();

        String[] words = normalized.isEmpty()
                ? new String[0]
                : normalized.toUpperCase().split("\\s+");

        String abbreviation = Arrays.stream(words)
                .filter(word -> !IGNORED_WORDS.contains(word))
                .map(word -> word.substring(0, 1))
                .collect(Collectors.joining());

        if (abbreviation.isBlank()) {
            throw new IllegalArgumentException(
                    "Name does not contain usable words."
            );
        }

        return abbreviation;
    }
}