package com.suraj.groundly.query.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.query.config.SecurityProperties;
import com.suraj.groundly.query.config.SlackProperties;
import com.suraj.groundly.query.support.StubServer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

class GroundlyAccountTest {

    private static final String TOKEN_REPLY =
            "{\"accessToken\":\"token-%d\",\"tokenType\":\"Bearer\",\"expiresIn\":900}";

    private final StubServer auth = new StubServer();
    private final MovableClock clock = new MovableClock(Instant.parse("2027-01-02T10:00:00Z"));
    private int issued;

    @AfterEach
    void stop() {
        auth.close();
    }

    @Test
    void swapsTheApiKeyForATokenAndKeepsItUntilShortlyBeforeItEnds() {
        auth.handle(
                GroundlyAccount.KEY_TOKEN_PATH,
                call -> StubServer.Reply.json(TOKEN_REPLY.formatted(++issued)));
        GroundlyAccount account = account(true, "gk_slack");

        assertThat(nameOf(account)).isEqualTo("token-1");
        assertThat(auth.calls(GroundlyAccount.KEY_TOKEN_PATH).get(0).body())
                .contains("\"apiKey\":\"gk_slack\"");

        clock.advance(Duration.ofMinutes(13));
        assertThat(nameOf(account)).isEqualTo("token-1");
        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertThat(nameOf(account)).isEqualTo("token-2");

        account.forget();
        assertThat(nameOf(account)).isEqualTo("token-3");
    }

    @Test
    void aRefusedKeyIsASetupProblem() {
        auth.reply(
                GroundlyAccount.KEY_TOKEN_PATH,
                401,
                "application/json",
                "{\"code\":\"API_KEY_INVALID\"}");
        assertThatThrownBy(() -> account(true, "gk_revoked").authentication().block())
                .isInstanceOf(SlackSetupException.class)
                .hasMessageContaining("SLACK_GROUNDLY_API_KEY");
    }

    @Test
    void aReplyWithoutATokenIsASetupProblem() {
        auth.reply(GroundlyAccount.KEY_TOKEN_PATH, 200, "application/json", "{}");
        assertThatThrownBy(() -> account(true, "gk_slack").authentication().block())
                .isInstanceOf(SlackSetupException.class);
    }

    @Test
    void withLoginOffThereIsNoAccountAndNoKeyIsNeeded() {
        GroundlyAccount account = account(false, "");
        assertThat(account.authentication().block()).isEqualTo(Optional.empty());
        assertThat(auth.calls()).isEmpty();
    }

    @Test
    void withLoginOnItWontStartWithoutAKey() {
        assertThatThrownBy(() -> account(true, " "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SLACK_GROUNDLY_API_KEY");
    }

    private static String nameOf(GroundlyAccount account) {
        return account.authentication().block().map(Authentication::getName).orElseThrow();
    }

    private GroundlyAccount account(boolean loginOn, String apiKey) {
        SlackProperties slack =
                new SlackProperties(
                        true,
                        "secret",
                        "",
                        apiKey,
                        auth.url(),
                        "http://slack.test",
                        "http://hooks.test/",
                        Duration.ofMinutes(5),
                        Duration.ofSeconds(10),
                        2,
                        8,
                        true,
                        "");
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        ReactiveJwtDecoder decoder =
                token ->
                        Mono.just(
                                Jwt.withTokenValue(token)
                                        .header("alg", "RS256")
                                        .subject(token)
                                        .claim("roles", List.of("USER"))
                                        .claims(
                                                claims ->
                                                        claims.putAll(
                                                                Map.of("iss", "http://auth.test")))
                                        .build());
        beans.registerSingleton("decoder", decoder);
        return new GroundlyAccount(
                slack,
                new SecurityProperties(loginOn, "http://auth.test", "", "groundly"),
                WebClient.builder(),
                beans.getBeanProvider(ReactiveJwtDecoder.class),
                clock);
    }

    /** A clock the test moves on by hand. */
    static final class MovableClock extends Clock {

        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
