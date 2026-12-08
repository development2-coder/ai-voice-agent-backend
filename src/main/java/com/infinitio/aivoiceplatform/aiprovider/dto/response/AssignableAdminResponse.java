package com.infinitio.aivoiceplatform.aiprovider.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Lightweight Admin information used by the
 * Super Admin provider assignment screen.
 *
 * Does not expose sensitive user information.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignableAdminResponse {

    private String publicId;

    private String fullName;

    private String email;
}