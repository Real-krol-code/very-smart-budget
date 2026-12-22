package org.example.budget.domain;

import java.util.UUID;

public record Allocation(
        UUID categoryId,
        int shareBasisPoints,
        long limitMinor
) {
}
