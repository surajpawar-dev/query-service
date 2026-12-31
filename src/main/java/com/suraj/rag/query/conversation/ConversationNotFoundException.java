package com.suraj.rag.query.conversation;

import com.suraj.rag.query.exception.ErrorCode;
import com.suraj.rag.query.platform.error.ApplicationException;
import java.util.UUID;

public class ConversationNotFoundException extends ApplicationException {

    public ConversationNotFoundException(UUID conversationId) {
        super(ErrorCode.CONVERSATION_NOT_FOUND, "Chat not found: " + conversationId);
    }
}
