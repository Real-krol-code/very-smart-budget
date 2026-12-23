package org.example.budget;

import java.util.UUID;

public record Allocation(
        UUID categoryId,
        int shareBasisPoints,
        long limitMinor
) {
}
