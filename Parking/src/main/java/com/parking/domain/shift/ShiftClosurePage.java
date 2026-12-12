package com.parking.domain.shift;

import com.parking.domain.entity.ShiftClosure;

import java.util.List;

/**
 * @param closures most recent first.
 * @param page     zero-based.
 */
public record ShiftClosurePage(List<ShiftClosure> closures, int page, int size, long totalElements, int totalPages) {

    public ShiftClosurePage {
        closures = List.copyOf(closures);
    }
}
