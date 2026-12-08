package ui.views;

import model.Batch;
import service.Inventory;
import ui.PageView;
import ui.components.UiComponents;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Expired and soon-to-expire batches. */
public final class AlertsView implements PageView {
    private final Inventory inventory;

    public AlertsView(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    // Limit alerts to expired batches and those due from today through seven days ahead.
    // Count both groups before applying the selected filter so the filter totals stay consistent.
    @Override
    public String render(Map<String, String> q, LocalDate effectiveDate) {
        String f = q.getOrDefault("filter", "");
        if (!List.of("", "soon", "expired").contains(f))
            f = "";
        final String filter = f;
        List<Batch> all = inventory.ordered();
        long
                soon =
                        all.stream()
                                .filter(
                                        b ->
                                                UiComponents.days(b, effectiveDate) >= 0
                                                        && UiComponents.days(b, effectiveDate) <= 7)
                                .count(),
                expired = all.stream().filter(b -> UiComponents.days(b, effectiveDate) < 0).count();
        List<Batch> rows =
                all.stream()
                        .filter(
                                b ->
                                        UiComponents.days(b, effectiveDate) <= 7
                                                && UiComponents.matches(b, "", "", filter, effectiveDate))
                        .toList();
        return UiComponents.heading(
                        "Alerts",
                        "Review expired batches and those expiring in the next seven days.",
                        "")
                + "<div class='pills'>"
                + pill("", "All (" + (soon + expired) + ")", f)
                + pill("soon", "Expiring soon (" + soon + ")", f)
                + pill("expired", "Expired (" + expired + ")", f)
                + "</div><section class='panel'>"
                + UiComponents.table(rows, true, effectiveDate)
                + "</section>";
    }

    static String pill(String f, String label, String selected) {
        return "<a class='pill "
                + (f.equals(selected) ? "selected" : "")
                + "' href='/?tab=alerts&filter="
                + f
                + "'>"
                + label
                + "</a>";
    }
}
