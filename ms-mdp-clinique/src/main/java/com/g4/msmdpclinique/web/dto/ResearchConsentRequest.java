package com.g4.msmdpclinique.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code granted} is an Object so that a string or a number is not silently turned into a boolean. */
public record ResearchConsentRequest(@Schema(type = "boolean", example = "true") Object granted) {
}
