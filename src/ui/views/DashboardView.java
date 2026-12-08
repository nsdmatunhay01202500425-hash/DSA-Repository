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

/** Dashboard: statistics, earliest batch and upcoming expirations. */
public final class DashboardView implements PageView {
    private final Inventory inventory;

    public DashboardView(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
    }

    // Use an ordered snapshot so the first nonexpired batch is the next one due.
    // Count expired batches separately and include today in the group due within seven days.
    @Override
    public String render(Map<String, String> query, LocalDate effectiveDate) {
        List<Batch> all = inventory.ordered();
        List<Batch> current =
                all.stream().filter(b -> UiComponents.days(b, effectiveDate) >= 0).toList();
        long expired = all.stream().filter(b -> UiComponents.days(b, effectiveDate) < 0).count();
        long soon = current.stream().filter(b -> UiComponents.days(b, effectiveDate) <= 7).count();
        StringBuilder out =
                new StringBuilder(
                        UiComponents.heading(
                                "Dashboard",
                                "Know what expires next and where to find it.",
                                UiComponents.btn("/?tab=inventory&mode=add", "+ Add batch")));
        out.append(
                "<div class='stats'>"
                        + UiComponents.stat("Inventory batches", all.size(), "")
                        + UiComponents.stat("Expiring in 7 days", soon, "yellow")
                        + UiComponents.stat("Expired batches", expired, "gray")
                        + UiComponents.stat("Product types", 30, "")
                        + "</div>");
        if (expired > 0)
            out.append(
                    "<div class='notice expired'>"
                            + expired
                            + " expired batch(es) need attention. <a href='/?tab=alerts&filter=expired'>Review expired batches →</a></div>");
        out.append(
                "<div class='dashboard-grid'><section class='panel priority'><div class='panel-heading'><h2>Nearest expiring product</h2><span class='muted'>From Min-Heap</span></div>");
        if (current.isEmpty())
            out.append("<p class='empty'>No unexpired batches available.</p>");
        else {
            Batch b = current.get(0);
            out.append(
                    "<div class='priority-inner'><div class='hero-icon'>"
                            + UiComponents.icon(b.section())
                            + "</div><div><h2 class='product-title'>"
                            + UiComponents.esc(b.product())
                            + "</h2>"
                            + UiComponents.status(b, effectiveDate)
                            + "<dl><dt>Expiration</dt><dd>"
                            + UiComponents.date(b)
                            + "</dd><dt>Quantity</dt><dd>"
                            + b.quantity()
                            + "</dd><dt>Batch ID</dt><dd>"
                            + b.id()
                            + "</dd><dt>Location</dt><dd>"
                            + UiComponents.place(b)
                            + "</dd></dl></div></div><div class='panel-footer'>"
                            + UiComponents.btn("/?tab=inventory&mode=edit&id=" + b.id(), "View batch")
                            + "</div>");
        }
        out.append(
                "</section><section class='panel'><div class='panel-heading'><h2>Upcoming expirations</h2><a href='/?tab=alerts&filter=soon'>View alerts →</a></div>");
        for (Batch b : current.stream().skip(1).limit(4).toList())
            out.append(
                    "<div class='list-row'>"
                            + UiComponents.icon(b.section())
                            + "<div class='grow'><strong>"
                            + UiComponents.esc(b.product())
                            + "</strong><small>"
                            + UiComponents.place(b)
                            + "</small></div>"
                            + UiComponents.status(b, effectiveDate)
                            + "</div>");
        if (current.size() < 2)
            out.append("<p class='empty'>No additional upcoming batches.</p>");
        out.append(
                "</section></div><section class='panel section-strip'><div class='panel-heading'><h2>Store sections</h2><a href='/?tab=sections'>Explore sections →</a></div><div class='mini-sections'>");
        for (Section s : Section.values())
            out.append(
                    "<a href='/?tab=sections&section="
                            + s.name()
                            + "'>"
                            + UiComponents.icon(s)
                            + "<span>"
                            + UiComponents.esc(s.label())
                            + "</span><small>Section "
                            + s.name()
                            + "</small></a>");
        return out + "</div></section>";
    }
}
