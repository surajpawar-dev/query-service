package com.suraj.groundly.query.conversation;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.test.StepVerifier;

class CurrentUserTest {

    private final CurrentUser currentUser = new CurrentUser();

    @Test
    void withLoginOffChatsBelongToTheLocalOwner() {
        StepVerifier.create(currentUser.id()).expectNext(CurrentUser.LOCAL_OWNER).verifyComplete();
    }

    @Test
    void aSignedInPersonIsTheTokenSubject() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("asha").build();

        StepVerifier.create(
                        currentUser
                                .id()
                                .contextWrite(
                                        ReactiveSecurityContextHolder.withAuthentication(
                                                new JwtAuthenticationToken(jwt, List.of()))))
                .expectNext("asha")
                .verifyComplete();
    }

    @Test
    void anotherKindOfSignInIsNotTrusted() {
        StepVerifier.create(
                        currentUser
                                .id()
                                .contextWrite(
                                        ReactiveSecurityContextHolder.withAuthentication(
                                                new TestingAuthenticationToken("x", "y"))))
                .expectNext(CurrentUser.LOCAL_OWNER)
                .verifyComplete();
    }
}
