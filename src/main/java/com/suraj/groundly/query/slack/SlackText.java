package com.suraj.groundly.query.slack;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Reading what Slack sends: form bodies and message text. */
final class SlackText {

    /** A mention of a user or app, such as {@code <@U012AB3CD>} or {@code <@U012AB3CD|name>}. */
    private static final Pattern MENTION = Pattern.compile("<@[A-Z0-9]+(?:\\|[^>]*)?>");

    private static final Pattern LINK = Pattern.compile("<(https?://[^|>]+)(?:\\|([^>]+))?>");

    private SlackText() {}

    /** The fields of an {@code application/x-www-form-urlencoded} body. */
    static Map<String, String> form(String body) {
        Map<String, String> fields = new HashMap<>();
        if (body == null || body.isEmpty()) {
            return fields;
        }
        for (String pair : body.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String name = equals < 0 ? pair : pair.substring(0, equals);
            String value = equals < 0 ? "" : pair.substring(equals + 1);
            fields.putIfAbsent(decode(name), decode(value));
        }
        return fields;
    }

    /** A message's text without the mentions in it, with Slack's links and escapes undone. */
    static String withoutMentions(String text) {
        if (text == null) {
            return "";
        }
        String plain = MENTION.matcher(text).replaceAll(" ");
        plain =
                LINK.matcher(plain)
                        .replaceAll(
                                match -> match.group(2) != null ? match.group(2) : match.group(1));
        return plain.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
                .replaceAll("\\s+", " ")
                .strip();
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
