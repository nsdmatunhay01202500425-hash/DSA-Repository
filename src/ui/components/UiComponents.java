package ui.components;

import app.WebAssets;
import model.Batch;
import model.Section;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Shared HTML components, expiration labels, filters and tables. */
public final class UiComponents {
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH);
    public static final String LIVE_HEAP_URL = "/?tab=heap&view=live";

    private UiComponents() {}

    // Escape values that will appear in HTML text or quoted attributes.
    // Use URL encoding separately for values placed in a query string.
    public static String esc(Object s) {
        return String.valueOf(s)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    // Reuse the section's image, color, and label wherever the corresponding batch is shown.
    public static String icon(Section section) {
        return "<span class='section-icon' style='background:"
                + section.color()
                + "'><img src='"
                + WebAssets.ICON_DIRECTORY
                + section.iconFile()
                + "' alt='"
                + esc(section.label())
                + " section icon'></span>";
    }

    // Keep page titles and actions consistent. Title and description are text, and action is HTML.
    public static String heading(String title, String desc, String action) {
        return "<div class='heading'><div><h1>"
                + esc(title)
                + "</h1><p>"
                + esc(desc)
                + "</p></div>"
                + action
                + "</div>";
    }

    public static String btn(String href, String text) {
        return "<a class='button' href='" + esc(href) + "'>" + esc(text) + "</a>";
    }

    // Display the stored expiration date and mark estimates separately from printed dates.
    public static String date(Batch b) {
        return b.expires().format(DATE)
                + (b.estimated() ? " <small class='muted'>(est.)</small>" : "");
    }

    // Compare calendar dates using the demo date when it is set.
    // A negative difference means expired, while zero means the batch is due today.
    public static long days(Batch b, LocalDate effectiveDate) {
        return ChronoUnit.DAYS.between(effectiveDate, b.expires());
    }

    public static String timing(long d) {
        return d < 0
                ? "Expired " + (-d) + "d ago"
                : d == 0 ? "Expires today" : d == 1 ? "1 day left" : d + " days left";
    }

    public static String status(Batch b, LocalDate effectiveDate) {
        return status(days(b, effectiveDate));
    }

    // Share one badge rule across views. Expired is gray, one day left is red,
    // and the other dates from today through seven days ahead are warnings.
    public static String status(long d) {
        return "<span class='status "
                + (d < 0 ? "expired" : d == 1 ? "one-day" : d <= 7 ? "warn" : "good")
                + "'>"
                + timing(d)
                + "</span>";
    }

    public static String place(Batch b) {
        return esc(b.section().label()) + " · Shelf " + b.shelf();
    }

    public static String stat(String label, long value, String type) {
        return "<div class='stat "
                + type
                + "'><span>"
                + label
                + "</span><strong>"
                + value
                + "</strong></div>";
    }

    // Search product, batch ID, shelf, and section name as one case-insensitive string.
    // Combine the text match with the selected section and date filter.
    public static boolean matches(
            Batch b, String q, String sec, String f, LocalDate effectiveDate) {
        String hay =
                (b.product() + " " + b.id() + " " + b.shelf() + " " + b.section().label())
                        .toLowerCase(Locale.ROOT);
        long d = days(b, effectiveDate);
        return hay.contains(q.toLowerCase(Locale.ROOT))
                && (sec.isEmpty() || sec.equals(b.section().name()))
                && (f.isEmpty()
                        || f.equals("soon") && d >= 0 && d <= 7
                        || f.equals("expired") && d < 0
                        || f.equals("good") && d > 7);
    }

    // Preserve the selected value when rebuilding filters or redisplaying a form.
    public static String option(String value, String text, String selected) {
        return "<option value='"
                + esc(value)
                + "'"
                + (value.equals(selected) ? " selected" : "")
                + ">"
                + esc(text)
                + "</option>";
    }

    public static String sectionOptions(String selected) {
        StringBuilder x = new StringBuilder();
        for (Section s : Section.values())
            x.append(option(s.name(), s.name() + " · " + s.label(), selected));
        return x.toString();
    }

    // Use the same batch rows for Inventory, section details, and Alerts.
    // The caller supplies the filtered list and decides whether to show edit and remove links.
    public static String table(List<Batch> list, boolean actions, LocalDate effectiveDate) {
        StringBuilder t =
                new StringBuilder(
                        "<div class='table-wrap'><table><thead><tr><th>Product / Batch</th><th>Section</th><th>Quantity</th><th>Expiration</th><th>Shelf</th><th>Status</th>"
                                + (actions ? "<th>Actions</th>" : "")
                                + "</tr></thead><tbody>");
        for (Batch b : list)
            t.append(
                    "<tr><td><div class='product-cell'>"
                            + icon(b.section())
                            + "<div><strong>"
                            + esc(b.product())
                            + "</strong><small>"
                            + b.id()
                            + "</small></div></div></td><td>"
                            + esc(b.section().label())
                            + "</td><td>"
                            + b.quantity()
                            + "</td><td>"
                            + date(b)
                            + "</td><td>"
                            + b.shelf()
                            + "</td><td>"
                            + status(b, effectiveDate)
                            + "</td>"
                            + (actions
                                    ? "<td class='actions'><a href='/?tab=inventory&mode=edit&id="
                                            + b.id()
                                            + "'>Edit</a><a class='danger-text' href='/?tab=inventory&mode=remove&id="
                                            + b.id()
                                            + "'>Remove</a></td>"
                                    : "")
                            + "</tr>");
        if (list.isEmpty())
            t.append(
                    "<tr><td colspan='"
                            + (actions ? 7 : 6)
                            + "' class='empty'>No matching batches.</td></tr>");
        return t
                + "</tbody></table></div><div class='table-footer'>"
                + list.size()
                + " batch(es)</div>";
    }

    public static String hidden(String name, String value) {
        return "<input type='hidden' name='" + name + "' value='" + esc(value) + "'>";
    }

    // Heap forms return to the live view, where the operator can see the result of an inventory change.
    public static String returnUrl(String tab) {
        return tab.equals("heap") ? LIVE_HEAP_URL : "/?tab=" + tab;
    }
}
