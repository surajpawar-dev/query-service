package com.suraj.groundly.query.slack;

import com.suraj.groundly.query.config.SlackProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Checks that a request came from Slack. Slack signs {@code v0:<timestamp>:<body>} with the app's
 * signing secret using HMAC-SHA256 and sends the result in {@code X-Slack-Signature}. A request
 * older than the allowed age is refused even when signed, so a captured request can't be replayed.
 */
@Component
@ConditionalOnProperty(prefix = "app.slack", name = "enabled", havingValue = "true")
public class SlackSignatureVerifier {

    static final String TIMESTAMP_HEADER = "X-Slack-Request-Timestamp";
    static final String SIGNATURE_HEADER = "X-Slack-Signature";
    static final String VERSION = "v0";

    private static final String ALGORITHM = "HmacSHA256";
    private static final char SEPARATOR = ':';
    private static final String VERSION_PREFIX = VERSION + "=";

    private final SecretKeySpec key;
    private final long maxAgeSeconds;
    private final Clock clock;

    public SlackSignatureVerifier(SlackProperties properties, Clock clock) {
        String secret = properties.signingSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "Set SLACK_SIGNING_SECRET to the Slack app's signing secret, or turn the"
                            + " Slack app off with SLACK_ENABLED=false");
        }
        this.key = new SecretKeySpec(secret.trim().getBytes(StandardCharsets.UTF_8), ALGORITHM);
        this.maxAgeSeconds = properties.maxRequestAge().toSeconds();
        this.clock = clock;
    }

    /** Whether the body was signed by Slack at the given time, and that time is recent. */
    public boolean isValid(String timestamp, String signature, String body) {
        if (timestamp == null || signature == null) {
            return false;
        }
        long sentAt;
        try {
            sentAt = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException notANumber) {
            return false;
        }
        if (Math.abs(clock.instant().getEpochSecond() - sentAt) > maxAgeSeconds) {
            return false;
        }
        // An empty body reaches the controller as null; Slack signed it as empty.
        byte[] expected =
                sign(timestamp.trim(), body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, signature.trim().getBytes(StandardCharsets.UTF_8));
    }

    /** The signature Slack would send for this body, such as {@code v0=a2114d57...}. */
    String sign(String timestamp, String body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            byte[] digest =
                    mac.doFinal(
                            (VERSION + SEPARATOR + timestamp + SEPARATOR + body)
                                    .getBytes(StandardCharsets.UTF_8));
            return VERSION_PREFIX + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | InvalidKeyException unavailable) {
            throw new IllegalStateException("HMAC-SHA256 is not available", unavailable);
        }
    }
}
