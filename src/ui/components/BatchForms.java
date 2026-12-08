package ui.components;

import model.Batch;
import model.Section;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Reusable add/edit forms and removal confirmation. */
public final class BatchForms {
    private final String token;

    public BatchForms(String token) {
        this.token = Objects.requireNonNull(token);
    }

    // Convert a saved batch to the same string fields used by the add and edit form.
    public static Map<String, String> toMap(Batch b) {
        return Map.of(
                "id",
                b.id(),
                "product",
                b.product(),
                "quantity",
                String.valueOf(b.quantity()),
                "expires",
                b.expires().toString(),
                "shelf",
                b.shelf(),
                "estimated",
                b.estimated() ? "yes" : "no");
    }

    // Share one form for creating, editing, and retrying a batch after a validation error.
    // Edits keep the existing batch ID, and the return tab decides where the operator goes afterward.
    public String form(Map<String, String> p, String action, String back) {
        boolean edit = action.equals("edit");
        StringBuilder x =
                new StringBuilder(
                        UiComponents.heading(
                                edit ? "Edit batch" : "Add batch",
                                "Each batch is one independent Min-Heap node.",
                                UiComponents.btn(UiComponents.returnUrl(back), "Back")));
        x.append(
                "<section class='panel form-panel'><form method='post' action='/action'>"
                        + UiComponents.hidden("token", token)
                        + UiComponents.hidden("action", action)
                        + UiComponents.hidden("back", back)
                        + "<div class='form-grid'><label>Batch ID<input name='id' required maxlength='30' pattern='[A-Za-z0-9\\-]+' placeholder='e.g. A-031' value='"
                        + UiComponents.esc(p.getOrDefault("id", ""))
                        + "' "
                        + (edit ? "readonly" : "")
                        + "></label><label>Product<select name='product' required><option value=''>Choose product</option>");
        for (Section s : Section.values()) {
            x.append("<optgroup label='" + UiComponents.esc(s.label()) + "'>");
            for (String product : s.products())
                x.append(UiComponents.option(product, product, p.getOrDefault("product", "")));
            x.append("</optgroup>");
        }
        x.append(
                "</select></label><label>Quantity<input name='quantity' type='number' min='1' max='1000000' required value='"
                        + UiComponents.esc(p.getOrDefault("quantity", ""))
                        + "'></label><label>Expiration date<input name='expires' type='date' required value='"
                        + UiComponents.esc(p.getOrDefault("expires", LocalDate.now().plusDays(1).toString()))
                        + "'></label><label>Storage shelf<select name='shelf' required><option value=''>Choose matching section shelf</option>");
        for (Section s : Section.values()) {
            x.append("<optgroup label='" + UiComponents.esc(s.label()) + "'>");
            for (int i = 1; i <= 3; i++)
                x.append(UiComponents.option(s.name() + i, s.name() + i, p.getOrDefault("shelf", "")));
            x.append("</optgroup>");
        }
        x.append(
                "</select><small>Must belong to the product's section.</small></label><label>Date source<select name='estimated'>"
                        + UiComponents.option("no", "Printed expiration date", p.getOrDefault("estimated", "no"))
                        + UiComponents.option(
                                "yes",
                                "Staff-estimated spoilage date",
                                p.getOrDefault("estimated", "no"))
                        + "</select></label></div><div class='form-actions'><button type='submit'>"
                        + (edit ? "Save changes" : "Add batch")
                        + "</button><a class='subtle' href='"
                        + UiComponents.returnUrl(back)
                        + "'>Cancel</a></div></form></section>");
        return x.toString();
    }

    // Show the specific batch before accepting a removal.
    // A minimum-removal form passes the expected root ID back to the action handler.
    public String confirm(
            Batch b, boolean minimum, String back, LocalDate effectiveDate) {
        return UiComponents.heading(
                        minimum ? "Remove minimum" : "Remove batch",
                        "Confirm that this batch has been sold, discarded or otherwise removed from stock.",
                        UiComponents.btn(UiComponents.returnUrl(back), "Cancel"))
                + "<section class='panel form-panel'><div class='product-cell'>"
                + UiComponents.icon(b.section())
                + "<div><h2>"
                + UiComponents.esc(b.product())
                + "</h2><p>"
                + b.id()
                + " · "
                + UiComponents.place(b)
                + " · "
                + b.quantity()
                + " units</p>"
                + UiComponents.status(b, effectiveDate)
                + "</div></div><p class='muted'>This permanently removes the batch and restores the Min-Heap property. It does not just dismiss an alert.</p><form method='post' action='/action'>"
                + UiComponents.hidden("token", token)
                + UiComponents.hidden("action", minimum ? "removeMin" : "remove")
                + UiComponents.hidden("back", back)
                + UiComponents.hidden("id", b.id())
                + "<button class='danger' type='submit'>Confirm removal</button></form></section>";
    }
}
