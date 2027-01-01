package com.suraj.groundly.query.dto;

import jakarta.validation.constraints.Size;

/**
 * A new chat's title, or a chat's new title.
 *
 * @param title leave it out when starting a chat to have the first question name it
 */
public record ConversationTitleRequest(
        @Size(max = ConversationTitleRequest.MAX_TITLE) String title) {

    public static final int MAX_TITLE = 200;
}
