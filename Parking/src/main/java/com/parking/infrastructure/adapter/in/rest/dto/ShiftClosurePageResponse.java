package com.parking.infrastructure.adapter.in.rest.dto;

import java.util.List;

/** @param content most recent closing first, without detail. */
public record ShiftClosurePageResponse(List<ShiftClosureResponse> content, int page, int size, long totalElements,
                                       int totalPages) {
}
