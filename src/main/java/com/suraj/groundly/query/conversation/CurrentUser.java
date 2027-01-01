package com.suraj.groundly.query.conversation;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Who is asking: the signed-in person, or one shared local owner while login is off. */
@Component
public class CurrentUser {

    /** Owner of chats saved while login is off. */
    public static final String LOCAL_OWNER = "local";

    public Mono<String> id() {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(Authentication::getName)
                .defaultIfEmpty(LOCAL_OWNER);
    }
}
