package com.suraj.groundly.query.platform.observability;

import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;

/** Keeps health checks and metric scrapes out of traces, so traces show real work only. */
@Configuration(proxyBeanMethods = false)
public class ObservabilityConfig {

    static final String ACTUATOR_PREFIX = "/actuator";

    @Bean
    ObservationPredicate skipActuatorRequests() {
        return (name, context) ->
                !(context instanceof ServerRequestObservationContext request)
                        || !request.getCarrier().getPath().value().startsWith(ACTUATOR_PREFIX);
    }
}
