package model;

import java.time.LocalDate;
import java.util.Objects;

public record Batch(
        String id,
        String product,
        int quantity,
        LocalDate expires,
        String shelf,
        boolean estimated) {
    public Batch {
        Objects.requireNonNull(id);
        Objects.requireNonNull(expires);
        Section s = Section.of(product);
        if (!id.matches("[A-Z0-9-]{1,30}"))
            throw new IllegalArgumentException(
                    "Batch ID must contain 1–30 letters, digits or hyphens.");
        if (quantity < 1 || quantity > 1000000)
            throw new IllegalArgumentException("Quantity must be 1–1,000,000.");
        if (!shelf.matches(s.name() + "[1-3]"))
            throw new IllegalArgumentException("Select a shelf in the product's section.");
    }

    public Section section() {
        return Section.of(product);
    }
}
