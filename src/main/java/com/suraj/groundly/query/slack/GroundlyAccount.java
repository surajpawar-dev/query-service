package com.suraj.groundly.query.slack;

import com.fasterxml.jackson.databind.JsonNode;
import com.suraj.groundly.query.config.SecurityProperties;
import com.suraj.groundly.query.config.SlackProperties;
import com.suraj.groundly.query.platform.aop.Monitored;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

/**
 * The Groundly account the Slack app answers as. With login on, the app's personal API key is
 * swapped for a short access token, which is kept until shortly before it ends. The token is
 * checked like any other, so the app sees only that account's documents and can never act as an
 * admin. With login off there is no account and questions run as the shared local owner.
 */
@Monitored
@Component
@ConditionalOnProperty(prefix = "app.slack", name = "enabled", havingValue = "true")
public class GroundlyAccount {

    static final String KEY_TOKEN_PATH = "/api/v1/auth/api-keys/token";
    private static final String API_KEY_FIELD = "apiKey";
    private static final String ACCESS_TOKEN_FIELD = "accessToken";
    private static final String EXPIRES_IN_FIELD = "expiresIn";
    private static final Duration RENEW_BEFORE_END = Duration.ofMinutes(1);
    private static final Duration EXCHANGE_TIMEOUT = Duration.ofSeconds(15);

    private static final String KEY_MISSING =
            "Set SLACK_GROUNDLY_API_KEY to a personal API key of the Groundly account the Slack app"
                    + " answers from";
    private static final String KEY_REFUSED =
            "Groundly didn't accept the Slack app's API key. It may have been revoked or run out;"
                    + " make a new key and set SLACK_GROUNDLY_API_KEY";
    private static final String NO_TOKEN = "The auth service gave no access token for the API key";

    private final boolean loginOn;
    private final String apiKey;
    private final WebClient auth;
    private final ObjectProvider<ReactiveJwtDecoder> decoder;
    private final Clock clock;
    private final AtomicReference<Session> session = new AtomicReference<>();

    /** A sign-in under way, shared by the questions that arrive while it runs. */
    private final AtomicReference<Mono<Authentication>> pending = new AtomicReference<>();

    private record Session(Authentication authentication, Instant renewAt) {}

    public GroundlyAccount(
            SlackProperties slack,
            SecurityProperties security,
            WebClient.Builder webClientBuilder,
            ObjectProvider<ReactiveJwtDecoder> decoder,
            Clock clock) {
        this.loginOn = security.enabled();
        this.apiKey = slack.groundlyApiKey() == null ? "" : slack.groundlyApiKey().trim();
        if (loginOn && apiKey.isEmpty()) {
            throw new IllegalStateException(KEY_MISSING);
        }
        this.auth = webClientBuilder.clone().baseUrl(slack.authBaseUrl()).build();
        this.decoder = decoder;
        this.clock = clock;
    }

    /** Who questions from Slack are asked as; empty with login off. */
    public Mono<Optional<Authentication>> authentication() {
        if (!loginOn) {
            return Mono.just(Optional.empty());
        }
        Session current = session.get();
        if (current != null && clock.instant().isBefore(current.renewAt())) {
            return Mono.just(Optional.of(current.authentication()));
        }
        return sharedSignIn().map(Optional::of);
    }

    /** Forgets the token, so the next question signs in again; used when a token is refused. */
    public void forget() {
        session.set(null);
    }

    private Mono<Authentication> sharedSignIn() {
        Mono<Authentication> running = pending.get();
        if (running != null) {
            return running;
        }
        AtomicReference<Mono<Authentication>> self = new AtomicReference<>();
        // Cleared as the result arrives, before anyone sees it, so a later renewal never gets this
        // finished sign-in back; and again if everyone waiting cancels.
        Mono<Authentication> started =
                signIn().doOnEach(signal -> pending.compareAndSet(self.get(), null))
                        .doFinally(signal -> pending.compareAndSet(self.get(), null))
                        .cache();
        self.set(started);
        if (pending.compareAndSet(null, started)) {
            return started;
        }
        Mono<Authentication> other = pending.get();
        return other != null ? other : started;
    }

    private Mono<Authentication> signIn() {
        return auth.post()
                .uri(KEY_TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(API_KEY_FIELD, apiKey))
                .retrieve()
                .bodyToMono(JsonNode.class)
                .timeout(EXCHANGE_TIMEOUT)
                .onErrorMap(
                        WebClientResponseException.class,
                        refused ->
                                refused.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)
                                                || refused.getStatusCode()
                                                        .isSameCodeAs(HttpStatus.FORBIDDEN)
                                        ? new SlackSetupException(KEY_REFUSED, refused)
                                        : refused)
                .flatMap(this::session);
    }

    private Mono<Authentication> session(JsonNode reply) {
        String token = reply.path(ACCESS_TOKEN_FIELD).asText("");
        if (token.isEmpty()) {
            return Mono.error(new SlackSetupException(NO_TOKEN));
        }
        Duration lifetime = Duration.ofSeconds(reply.path(EXPIRES_IN_FIELD).asLong(0));
        return decoder.getObject()
                .decode(token)
                .map(
                        jwt -> {
                            Authentication authentication = new JwtAuthenticationToken(jwt);
                            Instant renewAt =
                                    clock.instant().plus(lifetime).minus(RENEW_BEFORE_END);
                            session.set(new Session(authentication, renewAt));
                            return authentication;
                        });
    }
}
