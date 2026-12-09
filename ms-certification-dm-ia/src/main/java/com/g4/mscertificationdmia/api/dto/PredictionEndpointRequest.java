package com.g4.mscertificationdmia.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Option B: the researcher's prediction endpoint and an optional API key (stored encrypted, never returned). */
public record PredictionEndpointRequest(@NotBlank @Size(max = 2000) String url, @Size(max = 500) String apiKey) {

    @Override
    public String toString() {                     // never print the key
        return "PredictionEndpointRequest[url=" + url + ", apiKey=" + (apiKey == null ? "none" : "***") + "]";
    }
}
