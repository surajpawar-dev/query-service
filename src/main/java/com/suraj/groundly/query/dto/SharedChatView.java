package com.suraj.groundly.query.dto;

import java.time.Instant;
import java.util.List;

/**
 * What someone opening a share link sees. Nothing here names the owner.
 *
 * @param title the chat's title
 * @param audience who can open the link
 * @param sharedAt when the copy was taken
 * @param messages the questions and answers, oldest first
 */
public record SharedChatView(
        String title, ShareAudience audience, Instant sharedAt, List<SharedMessage> messages) {}
