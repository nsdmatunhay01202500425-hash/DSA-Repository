package ui.views;

import datastructure.MinHeap;
import model.Batch;
import service.Inventory;
import ui.PageView;
import ui.components.BatchForms;
import ui.components.UiComponents;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Live heap, demo clock, tree and array. */
public final class HeapView implements PageView {
    private final Inventory inventory;
    private final BatchForms forms;

    public HeapView(Inventory inventory, BatchForms forms) {
        this.inventory = Objects.requireNonNull(inventory);
        this.forms = Objects.requireNonNull(forms);
    }

    // The default heap tab demonstrates expiration changes against a simulated date.
    // The live view shows the actual heap and provides controls for changing inventory.
    @Override
    public String render(Map<String, String> q, LocalDate effectiveDate) {
        String mode = q.getOrDefault("mode", "");
        if (mode.equals("add"))
            return forms.form(Map.of(), "add", "heap");
        if (mode.equals("removeMin") && inventory.peek() != null) {
            return forms.confirm(inventory.peek(), true, "heap", effectiveDate);
        }
        String search = q.getOrDefault("q", "").trim();
        if ("live".equals(q.get("view"))) {
            return UiComponents.heading(
                            "Live Min-Heap",
                            "Changes made here affect inventory.",
                            UiComponents.btn("/?tab=heap", "Open demo clock"))
                    + heapView(effectiveDate, search, mode, "", false);
        }

        String clock;
        try {
            clock = demoClock(effectiveDate);
        } catch (DateTimeException ex) {
            return UiComponents.heading(
                    "Min-Heap",
                    "The effective date is outside the clock's supported range.",
                    UiComponents.btn("/?tab=heap&demoDate=today", "Reset to today"));
        }
        return UiComponents.heading(
                        "Min-Heap",
                        "Advance the effective date for the app.",
                        UiComponents.btn(UiComponents.LIVE_HEAP_URL, "Open live heap"))
                + "<p id='heap-clock-status' class='visually-hidden' role='status'></p>"
                + heapView(effectiveDate, search, mode, clock, true);
    }

    // Compute the next clock values on the server so the browser links use calendar dates.
    // Adding a month follows the calendar rather than assuming a fixed number of days.
    private static String demoClock(LocalDate date) {
        return "<section class='panel'><div class='panel-heading'><h2>Demo clock</h2>"
                + "<time id='demo-date' datetime='"
                + date
                + "'>"
                + date.format(UiComponents.DATE)
                + "</time></div>"
                + "<div class='clock-controls'>"
                + clockControl("day", "+1 day", date.plusDays(1))
                + clockControl("week", "+1 week", date.plusWeeks(1))
                + clockControl("month", "+1 month", date.plusMonths(1))
                + clockControl("reset", "Reset to today", null)
                + "</div></section>";
    }

    private static String clockControl(String action, String label, LocalDate date) {
        String url = "/?tab=heap&amp;demoDate=" + (date == null ? "today" : date);
        String style = date == null ? "subtle" : "button";
        return "<a id='clock-"
                + action
                + "' data-clock-control class='"
                + style
                + "' href='"
                + url
                + "'>"
                + label
                + "</a>";
    }

    private String heapView(
            LocalDate effectiveDate, String search, String mode, String clock, boolean demo) {
        List<Batch> nodes = inventory.nodes();
        // Build the demo heap from a snapshot of batches due on or after the effective date.
        if (demo) {
            List<Batch> remaining =
                    nodes.stream()
                            .filter(batch -> !batch.expires().isBefore(effectiveDate))
                            .toList();
            nodes = new MinHeap<>(Inventory.PRIORITY, remaining).snapshot();
        }
        // Search the exact array being rendered so the reported index matches the demo or live view.
        // Batch IDs can occur anywhere because the heap is ordered primarily by expiration date.
        Batch root = nodes.isEmpty() ? null : nodes.get(0);
        int found = -1;
        if (!search.isEmpty()) {
            for (int i = 0; i < nodes.size(); i++) {
                if (nodes.get(i).id().equalsIgnoreCase(search)) {
                    found = i;
                    break;
                }
            }
        }

        StringBuilder view = new StringBuilder("<div id='heap-view'>").append(clock);
        if (root != null) {
            view.append("<section class='panel root-banner'>")
                    .append(UiComponents.icon(root.section()))
                    .append("<div class='grow'><small>ROOT · EARLIEST EXPIRATION</small><h2>")
                    .append(UiComponents.esc(root.product()))
                    .append("</h2><span>")
                    .append(root.id())
                    .append(" · ")
                    .append(UiComponents.date(root))
                    .append(" · ")
                    .append(UiComponents.place(root))
                    .append("</span></div>")
                    .append(UiComponents.status(root, effectiveDate))
                    .append("</section>");
        }
        view.append("<div class='heap-grid'><section class='panel'><div class='panel-heading'>")
                .append("<h2>Heap visualization</h2><span class='muted' id='heap-node-count'>")
                .append(nodes.size())
                .append(" nodes</span></div>");
        if (nodes.isEmpty()) {
            view.append("<p class='empty'>")
                    .append(
                            demo
                                    ? "No batches remain on this demo date."
                                    : "Heap is empty. Insert a batch to begin.")
                    .append("</p>");
        } else {
            appendHeapTree(view, nodes, found, demo ? effectiveDate : null);
        }

        // Both views can peek and search. Only the live view offers insert and remove operations.
        String heapUrl = demo ? "/?tab=heap" : UiComponents.LIVE_HEAP_URL;
        view.append("</section><section class='panel operations'><h2>Heap operations</h2>");
        if (demo) {
            view.append(
                    "<p class='muted'>Use the live heap to insert or remove inventory batches.</p>");
        } else {
            view.append(
                    "<a class='operation' href='/?tab=heap&amp;view=live&amp;mode=add'><strong>+ Insert batch</strong>"
                            + "<small>Heapify-up · O(log n)</small></a>");
        }
        view.append("<a class='operation' href='")
                .append(UiComponents.esc(heapUrl + "&mode=peek"))
                .append("'><strong>Peek minimum</strong><small>Read root · O(1)</small></a>");
        if (!demo && root != null) {
            view.append(
                    "<a class='operation danger-text' href='/?tab=heap&amp;view=live&amp;mode=removeMin'>"
                            + "<strong>Remove minimum</strong><small>Heapify-down · O(log n)</small></a>");
        }
        if (mode.equals("peek")) {
            view.append("<p class='notice'>")
                    .append(
                            root == null
                                    ? "Heap is empty."
                                    : "Root: "
                                            + UiComponents.esc(root.product())
                                            + " ("
                                            + root.id()
                                            + "). No nodes moved.")
                    .append("</p>");
        }
        view.append("<form method='get' class='heap-search'>").append(UiComponents.hidden("tab", "heap"));
        if (!demo)
            view.append(UiComponents.hidden("view", "live"));
        view.append("<label>Search by batch ID<input name='q' placeholder='e.g. A-001' value='")
                .append(UiComponents.esc(search))
                .append(
                        "' required></label><button type='submit'>Search heap</button>"
                                + "<small class='muted'>Linear search · O(n)</small></form>");
        if (!search.isEmpty()) {
            view.append("<p class='notice'>")
                    .append(
                            found < 0
                                    ? "Not found after examining " + nodes.size() + " nodes."
                                    : "Found at index "
                                            + found
                                            + " after examining "
                                            + (found + 1)
                                            + " nodes.")
                    .append("</p>");
        }
        view.append(
                "</section></div><section class='panel'><div class='panel-heading'>"
                        + "<h2>Internal heap array</h2><span class='muted'>Zero-based indices</span></div><div class='array'>");
        for (int i = 0; i < nodes.size(); i++) {
            Batch batch = nodes.get(i);
            view.append("<div class='array-item ")
                    .append(i == found ? "found" : "")
                    .append("'><small>Index ")
                    .append(i)
                    .append("</small>")
                    .append(UiComponents.icon(batch.section()))
                    .append("<strong>")
                    .append(batch.id())
                    .append("</strong><span>")
                    .append(batch.expires().format(HEAP_DATE))
                    .append("</span>");
            if (demo && batch.expires().equals(effectiveDate))
                view.append(UiComponents.status(0));
            view.append("</div>");
        }
        return view.append("</div></section></div>").toString();
    }

    private static final DateTimeFormatter HEAP_DATE = DateTimeFormatter.ofPattern("MMM d");

    // Limit the tree drawing to four levels for readability. The array panel lists every node.
    // Use heap indices for parent links and stable batch IDs to match nodes during animation.
    private static void appendHeapTree(
            StringBuilder view, List<Batch> nodes, int found, LocalDate demoDate) {
        int visible = Math.min(nodes.size(), 15);
        int height = visible > 7 ? 330 : visible > 3 ? 250 : visible > 1 ? 170 : 90;
        view.append("<div class='tree-scroll'><div class='tree' style='height:")
                .append(height)
                .append(
                        "px'><svg viewBox='0 0 800 330' preserveAspectRatio='none' class='tree-lines' aria-hidden='true'>");
        for (int i = 1; i < visible; i++) {
            int parent = (i - 1) / 2;
            view.append("<line x1='")
                    .append(px(parent))
                    .append("' y1='")
                    .append(py(parent) * 330.0 / height)
                    .append("' x2='")
                    .append(px(i))
                    .append("' y2='")
                    .append(py(i) * 330.0 / height)
                    .append("'/>");
        }
        view.append("</svg>");
        for (int i = 0; i < visible; i++) {
            Batch batch = nodes.get(i);
            boolean dueToday = batch.expires().equals(demoDate);
            view.append("<div class='node ")
                    .append(i == 0 ? "root " : "")
                    .append(i == found ? "found " : "")
                    .append(dueToday ? "due-today" : "")
                    .append("' data-batch-id='")
                    .append(batch.id())
                    .append("' style='left:")
                    .append(px(i) / 8.0)
                    .append("%;top:")
                    .append(py(i))
                    .append("px' title='")
                    .append(UiComponents.esc(batch.id() + " · " + batch.product() + " · " + batch.expires()))
                    .append("'>")
                    .append(UiComponents.icon(batch.section()))
                    .append("<div><strong>")
                    .append(UiComponents.esc(batch.product()))
                    .append("</strong><small>")
                    .append(batch.expires().format(HEAP_DATE))
                    .append(" · ")
                    .append(batch.shelf())
                    .append("</small>");
            if (dueToday)
                view.append("<small class='due-label'>Expires today</small>");
            view.append("</div></div>");
        }
        view.append(
                        "</div></div><p class='muted small'>Root is the minimum. Siblings are not necessarily sorted. Showing first ")
                .append(visible)
                .append(" of ")
                .append(nodes.size())
                .append(" nodes; the full array is below.</p>");
    }

    // Index + 1 identifies the level through its highest set bit.
    // The horizontal position is the center of the node's slot among 2^level slots.
    static double px(int i) {
        int l = 31 - Integer.numberOfLeadingZeros(i + 1);
        int offset = i - ((1 << l) - 1);
        return 800.0 * (offset + .5) / (1 << l);
    }

    // Keep nodes on the same level aligned and space adjacent levels 80 pixels apart.
    static int py(int i) {
        return 40 + (31 - Integer.numberOfLeadingZeros(i + 1)) * 80;
    }
}
