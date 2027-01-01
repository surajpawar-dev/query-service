package com.suraj.groundly.query.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How many questions one person may ask each day. 0 turns the limit off. Admins, other services and
 * everyone while sign-in is off have no limit.
 *
 * @param questionsPerDay questions a person may ask each day
 * @param timeZone where a day starts and ends
 */
@Validated
@ConfigurationProperties(prefix = "app.usage")
public record UsageLimitProperties(@PositiveOrZero int questionsPerDay, @NotNull ZoneId timeZone) {}
