package com.infinitio.aivoiceplatform.master.usermenu.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request to replace the visible menu assignments for a user.
 */
public record AssignUserMenusRequest(

        @NotNull(message = "Menu public IDs are required.")
        @Size(max = 500, message = "Too many menus were supplied.")
        List<
                @NotNull(message = "Menu public ID cannot be null.")
                @Size(
                        min = 1,
                        max = 36,
                        message = "Menu public ID must be valid."
                )
                        String
                > menuPublicIds

) {
}