package com.g4.msmdpclinique.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** What an upload returns: the key to put in the DocumentReference, and the URL the file will be served at. */
public record FileUploadResponse(@JsonProperty("storage_key") String storageKey, String url) {
}
