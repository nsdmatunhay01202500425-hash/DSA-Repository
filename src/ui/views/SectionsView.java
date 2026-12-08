package ui.views;

import model.Batch;
import model.Section;
import service.Inventory;
import ui.PageView;
import ui.components.UiComponents;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Grocery sections and shelf-specific inventory. */
public final class SectionsView implements PageView {
    private final Inventory inventory;

    public SectionsView(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    // A selected section shows individual shelf counts and batch records.
    // The overview counts both expired batches and those due within seven days as needing attention.
    @Override
    public String render(Map<String, String> q, LocalDate effectiveDate) {
        String selection = q.getOrDefault("section", "");
        List<Batch> all = inventory.ordered();
        if (!selection.isEmpty()) {
            Section s;
            try {
                s = Section.valueOf(selection);
            } catch (IllegalArgumentException e) {
                return UiComponents.heading(
                        "Section not found",
                        "Choose a valid section.",
                        UiComponents.btn("/?tab=sections", "Back"));
            }
            List<Batch> rows = all.stream().filter(b -> b.section() == s).toList();
            StringBuilder x =
                    new StringBuilder(
                            UiComponents.heading(
                                    s.label(),
                                    "Section "
                                            + s.name()
                                            + " · "
                                            + s.storage()
                                            + " · 5 catalog products",
                                    UiComponents.btn("/?tab=sections", "All sections")));
            x.append("<div class='shelf-grid'>");
            for (int i = 1; i <= 3; i++) {
                String shelf = s.name() + i;
                long count = rows.stream().filter(b -> b.shelf().equals(shelf)).count();
                x.append(
                        "<div class='panel shelf'><strong>Shelf "
                                + shelf
                                + "</strong><span>"
                                + count
                                + " batches</span></div>");
            }
            return x
                    + "</div><section class='panel'>"
                    + UiComponents.table(rows, true, effectiveDate)
                    + "</section>";
        }
        StringBuilder x =
                new StringBuilder(
                        UiComponents.heading(
                                "Sections",
                                "Six perishable categories and their storage locations.",
                                ""));
        x.append("<div class='section-grid'>");
        for (Section s : Section.values()) {
            List<Batch> rows = all.stream().filter(b -> b.section() == s).toList();
            long urgent = rows.stream().filter(b -> UiComponents.days(b, effectiveDate) <= 7).count();
            x.append(
                    "<a class='panel section-card' href='/?tab=sections&section="
                            + s.name()
                            + "'><div class='section-card-top'>"
                            + UiComponents.icon(s)
                            + "<span class='muted'>Section "
                            + s.name()
                            + "</span></div><h2>"
                            + UiComponents.esc(s.label())
                            + "</h2><p>"
                            + UiComponents.esc(String.join(", ", s.products()))
                            + "</p><div class='section-meta'><span>"
                            + rows.size()
                            + " batches · 3 shelves</span><span class='"
                            + (urgent > 0 ? "urgent" : "muted")
                            + "'>"
                            + urgent
                            + " need attention</span></div></a>");
        }
        return x + "</div>";
    }
}
