package com.g4.msaigrc.api.dto;

import java.util.List;

public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {
    public PageResponse {
        content = List.copyOf(content);
    }
}
