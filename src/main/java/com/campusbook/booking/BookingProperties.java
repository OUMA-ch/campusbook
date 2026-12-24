package com.campusbook.booking;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Limits of the ETUDIANT role. A missing value stops the startup instead of removing the limit. */
@Validated
@ConfigurationProperties("campusbook.booking")
public record BookingProperties(@Positive int studentMaxAdvanceDays, @NotNull Duration studentMaxPerDay) {
}
