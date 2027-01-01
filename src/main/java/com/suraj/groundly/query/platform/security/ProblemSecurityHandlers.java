package com.suraj.groundly.query.platform.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.platform.error.ApiErrorCode;
import com.suraj.groundly.query.platform.error.CommonErrorCode;
import com.suraj.groundly.query.platform.error.ProblemDetails;
import com.suraj.groundly.query.platform.web.CorrelationIds;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Answers 401 and 403 from the security filters with the same problem body as the API. */
@Component
public class ProblemSecurityHandlers {

    private static final String BEARER_CHALLENGE = "Bearer";

    private final ObjectMapper objectMapper;

    public ProblemSecurityHandlers(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ServerAuthenticationEntryPoint entryPoint() {
        return (exchange, exception) -> {
            exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, BEARER_CHALLENGE);
            return write(exchange, CommonErrorCode.UNAUTHORIZED);
        };
    }

    public ServerAccessDeniedHandler accessDeniedHandler() {
        return (exchange, exception) -> write(exchange, CommonErrorCode.FORBIDDEN);
    }

    private Mono<Void> write(ServerWebExchange exchange, ApiErrorCode code) {
        ProblemDetail problem =
                ProblemDetails.of(
                        code,
                        code.title(),
                        exchange.getRequest().getPath().value(),
                        CorrelationIds.of(exchange));
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(code.status());
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return Mono.fromCallable(() -> toBuffer(response, problem))
                .flatMap(buffer -> response.writeWith(Mono.just(buffer)));
    }

    private DataBuffer toBuffer(ServerHttpResponse response, ProblemDetail problem)
            throws JsonProcessingException {
        return response.bufferFactory().wrap(objectMapper.writeValueAsBytes(problem));
    }
}
