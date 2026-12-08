package ui.views;

import model.Batch;
import model.Section;
import service.Inventory;
import ui.PageView;
import ui.components.BatchForms;
import ui.components.UiComponents;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Inventory: search, filters and batch management. */
public final class InventoryView implements PageView {
    private final Inventory inventory;
    private final BatchForms forms;

    public InventoryView(Inventory inventory, BatchForms forms) {
        this.inventory = Objects.requireNonNull(inventory);
        this.forms = Objects.requireNonNull(forms);
    }

    // Open add, edit, and removal forms from the inventory tab.
    // In list mode, filter the ordered batches by search text, section, and expiration status.
    @Override
    public String render(Map<String, String> q, LocalDate effectiveDate) {
        String mode = q.getOrDefault("mode", "");
        if (mode.equals("add"))
            return forms.form(Map.of(), "add", "inventory");
        if (mode.equals("edit") || mode.equals("remove")) {
            Batch b = inventory.find(q.getOrDefault("id", ""));
            if (b == null)
                return UiComponents.heading(
                        "Batch not found",
                        "The batch may have been removed.",
                        UiComponents.btn("/?tab=inventory", "Back to inventory"));
            return mode.equals("edit")
                    ? forms.form(BatchForms.toMap(b), "edit", "inventory")
                    : forms.confirm(b, false, "inventory", effectiveDate);
        }
        String search = q.getOrDefault("q", "").trim();
        String section = q.getOrDefault("section", "");
        String filter = q.getOrDefault("filter", "");
        List<Batch> list =
                inventory.ordered().stream()
                        .filter(b -> UiComponents.matches(b, search, section, filter, effectiveDate))
                        .toList();
        return UiComponents.heading(
                        "Inventory",
                        "Manage perishable product batches and shelf locations.",
                        UiComponents.btn("/?tab=inventory&mode=add", "+ Add batch"))
                + "<section class='panel'><form class='filters' method='get'><input type='hidden' name='tab' value='inventory'><label class='grow'>Search<input name='q' placeholder='Product, batch ID or shelf' value='"
                + UiComponents.esc(search)
                + "'></label><label>Section<select name='section'><option value=''>All sections</option>"
                + UiComponents.sectionOptions(section)
                + "</select></label><label>Status<select name='filter'>"
                + UiComponents.option("", "All statuses", filter)
                + UiComponents.option("soon", "Expiring soon", filter)
                + UiComponents.option("expired", "Expired", filter)
                + UiComponents.option("good", "Good", filter)
                + "</select></label><button type='submit'>Search</button><a class='subtle' href='/?tab=inventory'>Clear</a></form>"
                + UiComponents.table(list, true, effectiveDate)
                + "</section>";
    }
}
