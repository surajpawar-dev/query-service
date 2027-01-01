package com.suraj.groundly.query.conversation;

import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.platform.error.ApplicationException;
import java.util.UUID;

public class ConversationNotFoundException extends ApplicationException {

    public ConversationNotFoundException(UUID conversationId) {
        super(ErrorCode.CONVERSATION_NOT_FOUND, "Chat not found: " + conversationId);
    }
}
