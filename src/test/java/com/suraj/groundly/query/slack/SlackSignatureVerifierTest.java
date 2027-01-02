package com.suraj.groundly.query.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.query.config.SlackProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SlackSignatureVerifierTest {

    static final String SECRET = "8f742231b10e8888abcd99yyyzzz85a5";
    private static final Instant NOW = Instant.parse("2027-01-02T10:00:00Z");
    private static final String BODY = "token=x&team_id=T1&command=%2Fgroundly&text=leave+days";

    private final SlackSignatureVerifier verifier = verifier(SECRET);

    @Test
    void acceptsARequestSignedWithTheAppsSecret() {
        String timestamp = String.valueOf(NOW.getEpochSecond());
        assertThat(verifier.isValid(timestamp, verifier.sign(timestamp, BODY), BODY)).isTrue();
    }

    @Test
    void matchesSlacksOwnWorkedExample() {
        // From Slack's guide to verifying requests.
        SlackSignatureVerifier slacks =
                new SlackSignatureVerifier(
                        properties(SECRET),
                        Clock.fixed(Instant.ofEpochSecond(1531420618L), ZoneOffset.UTC));
        String body =
                "token=xyzz0WbapA4vBCDEFasx0q6G&team_id=T1DC2JH3J&team_domain=testteamnow&channel_id=G8PSS9T3V&channel_name=foobar&user_id=U2CERLKJA&user_name=roadrunner&command=%2Fwebhook-collect&text=&response_url=https%3A%2F%2Fhooks.slack.com%2Fcommands%2FT1DC2JH3J%2F397700885554%2F96rGlfmibIGlgcZRskXaIFfN&trigger_id=398738663015.47445629121.803a0bc887a14d10d2c447fce8b6703c";
        assertThat(
                        slacks.isValid(
                                "1531420618",
                                "v0=a2114d57b48eac39b9ad189dd8316235a7b4a8d21a10bd27519666489c69b503",
                                body))
                .isTrue();
    }

    @Test
    void refusesASignatureMadeWithAnotherSecret() {
        String timestamp = String.valueOf(NOW.getEpochSecond());
        String forged = verifier("another-secret").sign(timestamp, BODY);
        assertThat(verifier.isValid(timestamp, forged, BODY)).isFalse();
    }

    @Test
    void refusesAChangedBody() {
        String timestamp = String.valueOf(NOW.getEpochSecond());
        String signature = verifier.sign(timestamp, BODY);
        assertThat(verifier.isValid(timestamp, signature, BODY + "&is_admin=true")).isFalse();
    }

    @Test
    void refusesOldAndFutureRequestsSoTheyCantBeReplayed() {
        for (Duration shift : new Duration[] {Duration.ofMinutes(-6), Duration.ofMinutes(6)}) {
            String timestamp = String.valueOf(NOW.plus(shift).getEpochSecond());
            assertThat(verifier.isValid(timestamp, verifier.sign(timestamp, BODY), BODY)).isFalse();
        }
        String recent = String.valueOf(NOW.minus(Duration.ofMinutes(4)).getEpochSecond());
        assertThat(verifier.isValid(recent, verifier.sign(recent, BODY), BODY)).isTrue();
    }

    @Test
    void refusesMissingOrUnreadableHeaders() {
        String timestamp = String.valueOf(NOW.getEpochSecond());
        String signature = verifier.sign(timestamp, BODY);
        assertThat(verifier.isValid(null, signature, BODY)).isFalse();
        assertThat(verifier.isValid(timestamp, null, BODY)).isFalse();
        assertThat(verifier.isValid("soon", signature, BODY)).isFalse();
        assertThat(verifier.isValid(timestamp, "v0=zz", BODY)).isFalse();
        assertThat(verifier.isValid(timestamp, signature.replace("v0=", "v1="), BODY)).isFalse();
    }

    @Test
    void anEmptyBodyCanStillBeChecked() {
        String timestamp = String.valueOf(NOW.getEpochSecond());
        assertThat(verifier.isValid(timestamp, verifier.sign(timestamp, ""), null)).isTrue();
    }

    @Test
    void wontStartWithoutASigningSecret() {
        assertThatThrownBy(() -> verifier(" "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SLACK_SIGNING_SECRET");
    }

    private static SlackSignatureVerifier verifier(String secret) {
        return new SlackSignatureVerifier(properties(secret), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    static SlackProperties properties(String secret) {
        return new SlackProperties(
                true,
                secret,
                "xoxb-test",
                "gk_test",
                "http://auth.test",
                "http://slack.test/api",
                "http://hooks.test/",
                Duration.ofMinutes(5),
                Duration.ofSeconds(10),
                2,
                8,
                true,
                "");
    }
}
