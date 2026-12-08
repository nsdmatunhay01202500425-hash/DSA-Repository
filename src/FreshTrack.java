import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Local, server-rendered Java web application. No database or external dependencies. */
public final class FreshTrack {
    static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH);
    static final String TOKEN = UUID.randomUUID().toString();
    private static final String DEMO_DATE_COOKIE = "freshtrackDemoDate";
    private static final String SECTION_ICON_DIRECTORY = "/assets/icons/";
    private final Inventory inventory;

    FreshTrack(Inventory inventory) {
        this.inventory = inventory;
    }

    // An optional port and inventory file make it possible to run a separate test instance.
    // The server binds to the loopback address so the app is accessible on this computer.
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        Path path = Path.of(args.length > 1 ? args[1] : "data/inventory.json");
        FreshTrack app = new FreshTrack(new Inventory(path));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", app::handle);
        server.start();
        System.out.println(
                "FreshTrack: http://localhost:"
                        + server.getAddress().getPort()
                        + "  (Ctrl+C to stop)");
        System.out.println("Inventory file: " + path.toAbsolutePath());
    }

    // Serialize requests so a page cannot read the shared inventory midway through an update.
    private synchronized void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = params(ex.getRequestURI().getRawQuery());

            // Serve the bundled web assets before reading the demo date or routing a page.
            if (path.equals("/style.css")) {
                send(ex, 200, "text/css", CSS);
                return;
            }
            if (path.equals("/heap.js")) {
                send(ex, 200, "text/javascript", HEAP_SCRIPT);
                return;
            }
            if (path.startsWith(SECTION_ICON_DIRECTORY)) {
                sendSectionIcon(ex, path);
                return;
            }
            if (path.equals("/favicon.ico")) {
                ex.sendResponseHeaders(204, -1);
                return;
            }

            LocalDate effectiveDate = effectiveDate(ex);
            // Live inventory changes go through form POSTs.
            // Demo controls only change the browser's effective date.
            if (ex.getRequestMethod().equals("POST")) {
                if (!path.equals("/action")) {
                    send(ex, 404, "text/plain", "Not found");
                    return;
                }
                // Read one byte past the 16 KiB limit to detect an oversized form.
                // Only process the form if its token matches this running app.
                byte[] data = ex.getRequestBody().readNBytes(16385);
                if (data.length > 16384) {
                    send(ex, 413, "text/plain", "Request too large");
                    return;
                }
                Map<String, String> p = params(new String(data, StandardCharsets.UTF_8));
                if (!TOKEN.equals(p.get("token"))) {
                    send(ex, 403, "text/plain", "Invalid form token. Reload the page.");
                    return;
                }

                String action = p.getOrDefault("action", "");
                String back =
                        p.getOrDefault("back", "inventory").equals("heap") ? "heap" : "inventory";
                try {
                    String id = p.getOrDefault("id", "").trim().toUpperCase(Locale.ROOT);
                    String message =
                            switch (action) {
                                case "add" -> {
                                    inventory.add(batch(p, id));
                                    yield "Batch " + id + " added. Heap reorganized.";
                                }
                                case "edit" -> {
                                    inventory.update(id, batch(p, id));
                                    yield "Batch " + id + " updated. Heap reorganized.";
                                }
                                case "remove" -> {
                                    inventory.remove(id);
                                    yield "Batch " + id + " removed. Heap reorganized.";
                                }
                                case "removeMin" -> {
                                    // Check the confirmed ID against the current root in case the heap
                                    // changed while the confirmation page was open.
                                    if (inventory.peek() == null
                                            || !inventory.peek().id().equals(id))
                                        throw new IllegalArgumentException(
                                                "The minimum has changed. Review the current root.");
                                    yield "Minimum "
                                            + inventory.removeMin().id()
                                            + " removed. Heapify-down completed.";
                                }
                                default -> throw new IllegalArgumentException("Unknown operation.");
                            };
                    // Redirect to a GET so refreshing the result page does not repeat the inventory change.
                    redirect(ex, returnUrl(back) + "&notice=" + url(message));
                // Show validation feedback and reuse the submitted fields for add and edit forms.
                } catch (IllegalArgumentException | DateTimeException e) {
                    send(
                            ex,
                            400,
                            "text/html",
                            page(
                                    back,
                                    effectiveDate,
                                    "<div class='notice error'>"
                                            + esc(e.getMessage())
                                            + "</div>"
                                            + (action.equals("add") || action.equals("edit")
                                                    ? form(p, action, back)
                                                    : "<a class='button' href='"
                                                            + returnUrl(back)
                                                            + "'>Return</a>")));
                } catch (IOException e) {
                    send(
                            ex,
                            500,
                            "text/html",
                            page(
                                    back,
                                    effectiveDate,
                                    "<div class='notice error'>Unable to save inventory. Your changes were not applied.</div><a class='button' href='"
                                            + returnUrl(back)
                                            + "'>Return</a>"));
                }
                return;
            }

            if (!ex.getRequestMethod().equals("GET")) {
                send(ex, 405, "text/plain", "Method not allowed");
                return;
            }
            if (!path.equals("/")) {
                send(ex, 404, "text/plain", "Not found");
                return;
            }
            // The root URL uses the tab parameter to select a view. Unknown tabs use Dashboard.
            // Every view receives the same effective date for this request.
            String tab = q.getOrDefault("tab", "dashboard");
            if (!List.of("dashboard", "inventory", "sections", "heap", "alerts").contains(tab))
                tab = "dashboard";
            if (tab.equals("heap") && q.containsKey("demoDate")) {
                updateDemoDate(ex, q);
                return;
            }
            String content =
                    switch (tab) {
                        case "inventory" -> inventoryPage(q, effectiveDate);
                        case "sections" -> sections(q, effectiveDate);
                        case "heap" -> heap(q, effectiveDate);
                        case "alerts" -> alerts(q, effectiveDate);
                        default -> dashboard(effectiveDate);
                    };
            String notice = q.getOrDefault("notice", "");
            send(
                    ex,
                    200,
                    "text/html",
                    page(
                            tab,
                            effectiveDate,
                            (notice.isBlank()
                                            ? ""
                                            : "<div class='notice' role='status'>"
                                                    + esc(notice)
                                                    + "</div>")
                                    + content));
        } catch (IllegalArgumentException e) {
            send(ex, 400, "text/plain", "Invalid request.");
        } finally {
            ex.close();
        }
    }

    // A session cookie shares the effective date across views.
    // Without a valid cookie, use today.
    private static LocalDate effectiveDate(HttpExchange ex) {
        String prefix = DEMO_DATE_COOKIE + "=";
        String cookies = ex.getRequestHeaders().getFirst("Cookie");
        if (cookies != null) {
            for (String cookie : cookies.split(";")) {
                String entry = cookie.trim();
                if (entry.startsWith(prefix)) {
                    LocalDate date = parseDemoDate(entry.substring(prefix.length()));
                    if (date != null)
                        return date;
                }
            }
        }
        return LocalDate.now();
    }

    private static LocalDate parseDemoDate(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException ex) {
            return null;
        }
    }

    // Redirect after setting the cookie so refreshing the page does not reapply the clock command.
    private static void updateDemoDate(HttpExchange ex, Map<String, String> query)
            throws IOException {
        String requestedDate = query.remove("demoDate");
        String cookie = DEMO_DATE_COOKIE + "=";
        // Reset expires the cookie so the next request follows the computer's current date.
        if (requestedDate.equals("today")) {
            cookie += "; Max-Age=0";
        } else {
            LocalDate date = parseDemoDate(requestedDate);
            if (date == null) {
                send(ex, 400, "text/plain", "Invalid demo date.");
                return;
            }
            cookie += date;
        }
        ex.getResponseHeaders().add("Set-Cookie", cookie + "; Path=/; HttpOnly; SameSite=Lax");
        String destination =
                query.entrySet().stream()
                        .map(entry -> url(entry.getKey()) + "=" + url(entry.getValue()))
                        .collect(Collectors.joining("&", "/?", ""));
        redirect(ex, destination);
    }

    // Parse the typed form values before constructing a batch.
    // The Batch constructor checks inventory rules such as quantity and shelf membership.
    static Inventory.Batch batch(Map<String, String> p, String id) {
        return new Inventory.Batch(
                id,
                p.getOrDefault("product", ""),
                Integer.parseInt(p.getOrDefault("quantity", "0")),
                LocalDate.parse(p.getOrDefault("expires", "")),
                p.getOrDefault("shelf", ""),
                "yes".equals(p.get("estimated")));
    }

    // Query strings and URL-encoded forms share the same decoding rules.
    // Split each pair before decoding so encoded separators can be part of a value.
    static Map<String, String> params(String raw) {
        Map<String, String> m = new LinkedHashMap<>();
        if (raw != null)
            for (String part : raw.split("&")) {
                String[] a = part.split("=", 2);
                m.put(
                        URLDecoder.decode(a[0], StandardCharsets.UTF_8),
                        a.length == 2 ? URLDecoder.decode(a[1], StandardCharsets.UTF_8) : "");
            }
        return m;
    }

    static String url(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    // Escape values that will appear in HTML text or quoted attributes.
    // Use URL encoding separately for values placed in a query string.
    static String esc(Object s) {
        return String.valueOf(s)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    // Encode the body before measuring its byte length for HTTP.
    // Shared headers prevent caching stale views and constrain what the browser can load.
    static void send(HttpExchange ex, int code, String mime, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", mime + "; charset=UTF-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders()
                .set(
                        "Content-Security-Policy",
                        "default-src 'none'; script-src 'self'; connect-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'");
        ex.sendResponseHeaders(code, bytes.length);
        ex.getResponseBody().write(bytes);
    }

    static void redirect(HttpExchange ex, String destination) throws IOException {
        ex.getResponseHeaders().set("Location", destination);
        ex.sendResponseHeaders(303, -1);
    }

    // Serve only the icon paths assigned to inventory sections.
    // Load the SVG from the Java classpath so it works from the packaged JAR.
    private static void sendSectionIcon(HttpExchange ex, String path) throws IOException {
        boolean knownIcon = Arrays.stream(Inventory.Section.values())
                .anyMatch(section -> path.equals(SECTION_ICON_DIRECTORY + section.iconFile));
        if (!knownIcon) {
            send(ex, 404, "text/plain", "Not found");
            return;
        }

        try (InputStream svg = FreshTrack.class.getResourceAsStream(path)) {
            if (svg == null) {
                send(ex, 404, "text/plain", "Not found");
                return;
            }
            send(ex, 200, "image/svg+xml", new String(svg.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    // Reuse the section's image, color, and label wherever the corresponding batch is shown.
    static String icon(Inventory.Section section) {
        return "<span class='section-icon' style='background:"
                + section.color
                + "'><img src='"
                + SECTION_ICON_DIRECTORY
                + section.iconFile
                + "' alt='"
                + esc(section.label)
                + " section icon'></span>";
    }

    // Supply the SVG shapes for the navigation symbols. The surrounding links carry the labels.
    static String navIcon(String t) {
        return switch (t) {
            case "dashboard" -> "<path d='m3 10 9-7 9 7v10h-6v-6H9v6H3z'/>";
            case "inventory" -> "<path d='m3 7 9-4 9 4v10l-9 4-9-4zM3 7l9 5 9-5M12 12v9'/>";
            case "sections" ->
                    "<rect x='3' y='3' width='7' height='7' rx='1'/><rect x='14' y='3' width='7' height='7' rx='1'/><rect x='3' y='14' width='7' height='7' rx='1'/><rect x='14' y='14' width='7' height='7' rx='1'/>";
            case "heap" ->
                    "<circle cx='12' cy='5' r='3'/><circle cx='5' cy='19' r='3'/><circle cx='19' cy='19' r='3'/><path d='M10 8 6 16m8-8 4 8'/>";
            default -> "<path d='M18 8a6 6 0 0 0-12 0c0 7-3 8-3 9h18c0-1-3-2-3-9M10 21h4'/>";
        };
    }

    static String svgNav(String t) {
        return "<svg class='nav-icon' viewBox='0 0 24 24' fill='none' stroke='currentColor' stroke-width='1.7' stroke-linejoin='round' stroke-linecap='round' aria-hidden='true'>"
                + navIcon(t)
                + "</svg>";
    }

    // Wrap each view in the shared page layout, including the active tab and effective date.
    // The body content is HTML already assembled by the selected view.
    static String page(String tab, LocalDate effectiveDate, String content) {
        StringBuilder nav = new StringBuilder();
        String[][] tabs = {
            {"dashboard", "Dashboard"},
            {"inventory", "Inventory"},
            {"sections", "Sections"},
            {"heap", "Min-Heap"},
            {"alerts", "Alerts"}
        };
        for (String[] t : tabs)
            nav.append(
                    "<a class='nav "
                            + (t[0].equals(tab) ? "active" : "")
                            + "' "
                            + (t[0].equals(tab) ? "aria-current='page'" : "")
                            + " href='/?tab="
                            + t[0]
                            + "'>"
                            + svgNav(t[0])
                            + t[1]
                            + "</a>");
        return "<!doctype html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'><title>FreshTrack | Grocery inventory</title><link rel='stylesheet' href='/style.css'><script src='/heap.js' defer></script></head><body><aside><a class='brand' href='/'><svg viewBox='0 0 36 36' aria-hidden='true'><path fill='#32955e' d='M6 30C0 13 15 4 32 4c0 17-10 29-24 26z'/><path d='M6 31 25 12' stroke='white' stroke-width='2.5' stroke-linecap='round'/></svg><span>FreshTrack<small>Grocery inventory</small></span></a><nav aria-label='Main navigation'>"
                + nav
                + "</nav><div class='aside-foot'>LOCAL WORKSPACE<br><span>IC 217 · Min-Heap</span></div></aside><main><header><span class='muted'>Inventory workspace</span><span class='date' id='effective-date'>Effective date <time datetime='"
                + effectiveDate
                + "'>"
                + effectiveDate.format(DATE)
                + "</time></span><span class='operator'>Store operator</span></header><div class='content'>"
                + content
                + "</div></main></body></html>";
    }

    // Keep page titles and actions consistent. Title and description are text, and action is HTML.
    static String heading(String title, String desc, String action) {
        return "<div class='heading'><div><h1>"
                + esc(title)
                + "</h1><p>"
                + esc(desc)
                + "</p></div>"
                + action
                + "</div>";
    }

    static String btn(String href, String text) {
        return "<a class='button' href='" + esc(href) + "'>" + esc(text) + "</a>";
    }

    // Display the stored expiration date and mark estimates separately from printed dates.
    static String date(Inventory.Batch b) {
        return b.expires().format(DATE)
                + (b.estimated() ? " <small class='muted'>(est.)</small>" : "");
    }

    // Compare calendar dates using the demo date when it is set.
    // A negative difference means expired, while zero means the batch is due today.
    static long days(Inventory.Batch b, LocalDate effectiveDate) {
        return ChronoUnit.DAYS.between(effectiveDate, b.expires());
    }

    static String timing(long d) {
        return d < 0
                ? "Expired " + (-d) + "d ago"
                : d == 0 ? "Expires today" : d == 1 ? "1 day left" : d + " days left";
    }

    static String status(Inventory.Batch b, LocalDate effectiveDate) {
        return status(days(b, effectiveDate));
    }

    // Share one badge rule across views. Expired is gray, one day left is red,
    // and the other dates from today through seven days ahead are warnings.
    static String status(long d) {
        return "<span class='status "
                + (d < 0 ? "expired" : d == 1 ? "one-day" : d <= 7 ? "warn" : "good")
                + "'>"
                + timing(d)
                + "</span>";
    }

    static String place(Inventory.Batch b) {
        return esc(b.section().label) + " · Shelf " + b.shelf();
    }

    static String stat(String label, long value, String type) {
        return "<div class='stat "
                + type
                + "'><span>"
                + label
                + "</span><strong>"
                + value
                + "</strong></div>";
    }

    // Use an ordered snapshot so the first nonexpired batch is the next one due.
    // Count expired batches separately and include today in the group due within seven days.
    String dashboard(LocalDate effectiveDate) {
        List<Inventory.Batch> all = inventory.ordered();
        List<Inventory.Batch> current =
                all.stream().filter(b -> days(b, effectiveDate) >= 0).toList();
        long expired = all.stream().filter(b -> days(b, effectiveDate) < 0).count();
        long soon = current.stream().filter(b -> days(b, effectiveDate) <= 7).count();
        StringBuilder out =
                new StringBuilder(
                        heading(
                                "Dashboard",
                                "Know what expires next and where to find it.",
                                btn("/?tab=inventory&mode=add", "+ Add batch")));
        out.append(
                "<div class='stats'>"
                        + stat("Inventory batches", all.size(), "")
                        + stat("Expiring in 7 days", soon, "yellow")
                        + stat("Expired batches", expired, "gray")
                        + stat("Product types", 30, "")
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
            Inventory.Batch b = current.get(0);
            out.append(
                    "<div class='priority-inner'><div class='hero-icon'>"
                            + icon(b.section())
                            + "</div><div><h2 class='product-title'>"
                            + esc(b.product())
                            + "</h2>"
                            + status(b, effectiveDate)
                            + "<dl><dt>Expiration</dt><dd>"
                            + date(b)
                            + "</dd><dt>Quantity</dt><dd>"
                            + b.quantity()
                            + "</dd><dt>Batch ID</dt><dd>"
                            + b.id()
                            + "</dd><dt>Location</dt><dd>"
                            + place(b)
                            + "</dd></dl></div></div><div class='panel-footer'>"
                            + btn("/?tab=inventory&mode=edit&id=" + b.id(), "View batch")
                            + "</div>");
        }
        out.append(
                "</section><section class='panel'><div class='panel-heading'><h2>Upcoming expirations</h2><a href='/?tab=alerts&filter=soon'>View alerts →</a></div>");
        for (Inventory.Batch b : current.stream().skip(1).limit(4).toList())
            out.append(
                    "<div class='list-row'>"
                            + icon(b.section())
                            + "<div class='grow'><strong>"
                            + esc(b.product())
                            + "</strong><small>"
                            + place(b)
                            + "</small></div>"
                            + status(b, effectiveDate)
                            + "</div>");
        if (current.size() < 2)
            out.append("<p class='empty'>No additional upcoming batches.</p>");
        out.append(
                "</section></div><section class='panel section-strip'><div class='panel-heading'><h2>Store sections</h2><a href='/?tab=sections'>Explore sections →</a></div><div class='mini-sections'>");
        for (Inventory.Section s : Inventory.Section.values())
            out.append(
                    "<a href='/?tab=sections&section="
                            + s.name()
                            + "'>"
                            + icon(s)
                            + "<span>"
                            + esc(s.label)
                            + "</span><small>Section "
                            + s.name()
                            + "</small></a>");
        return out + "</div></section>";
    }

    // Open add, edit, and removal forms from the inventory tab.
    // In list mode, filter the ordered batches by search text, section, and expiration status.
    String inventoryPage(Map<String, String> q, LocalDate effectiveDate) {
        String mode = q.getOrDefault("mode", "");
        if (mode.equals("add"))
            return form(Map.of(), "add", "inventory");
        if (mode.equals("edit") || mode.equals("remove")) {
            Inventory.Batch b = inventory.find(q.getOrDefault("id", ""));
            if (b == null)
                return heading(
                        "Batch not found",
                        "The batch may have been removed.",
                        btn("/?tab=inventory", "Back to inventory"));
            return mode.equals("edit")
                    ? form(toMap(b), "edit", "inventory")
                    : confirm(b, false, "inventory", effectiveDate);
        }
        String search = q.getOrDefault("q", "").trim();
        String section = q.getOrDefault("section", "");
        String filter = q.getOrDefault("filter", "");
        List<Inventory.Batch> list =
                inventory.ordered().stream()
                        .filter(b -> matches(b, search, section, filter, effectiveDate))
                        .toList();
        return heading(
                        "Inventory",
                        "Manage perishable product batches and shelf locations.",
                        btn("/?tab=inventory&mode=add", "+ Add batch"))
                + "<section class='panel'><form class='filters' method='get'><input type='hidden' name='tab' value='inventory'><label class='grow'>Search<input name='q' placeholder='Product, batch ID or shelf' value='"
                + esc(search)
                + "'></label><label>Section<select name='section'><option value=''>All sections</option>"
                + sectionOptions(section)
                + "</select></label><label>Status<select name='filter'>"
                + option("", "All statuses", filter)
                + option("soon", "Expiring soon", filter)
                + option("expired", "Expired", filter)
                + option("good", "Good", filter)
                + "</select></label><button type='submit'>Search</button><a class='subtle' href='/?tab=inventory'>Clear</a></form>"
                + table(list, true, effectiveDate)
                + "</section>";
    }

    // Search product, batch ID, shelf, and section name as one case-insensitive string.
    // Combine the text match with the selected section and date filter.
    static boolean matches(
            Inventory.Batch b, String q, String sec, String f, LocalDate effectiveDate) {
        String hay =
                (b.product() + " " + b.id() + " " + b.shelf() + " " + b.section().label)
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
    static String option(String value, String text, String selected) {
        return "<option value='"
                + esc(value)
                + "'"
                + (value.equals(selected) ? " selected" : "")
                + ">"
                + esc(text)
                + "</option>";
    }

    static String sectionOptions(String selected) {
        StringBuilder x = new StringBuilder();
        for (Inventory.Section s : Inventory.Section.values())
            x.append(option(s.name(), s.name() + " · " + s.label, selected));
        return x.toString();
    }

    // Use the same batch rows for Inventory, section details, and Alerts.
    // The caller supplies the filtered list and decides whether to show edit and remove links.
    static String table(List<Inventory.Batch> list, boolean actions, LocalDate effectiveDate) {
        StringBuilder t =
                new StringBuilder(
                        "<div class='table-wrap'><table><thead><tr><th>Product / Batch</th><th>Section</th><th>Quantity</th><th>Expiration</th><th>Shelf</th><th>Status</th>"
                                + (actions ? "<th>Actions</th>" : "")
                                + "</tr></thead><tbody>");
        for (Inventory.Batch b : list)
            t.append(
                    "<tr><td><div class='product-cell'>"
                            + icon(b.section())
                            + "<div><strong>"
                            + esc(b.product())
                            + "</strong><small>"
                            + b.id()
                            + "</small></div></div></td><td>"
                            + esc(b.section().label)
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

    // A selected section shows individual shelf counts and batch records.
    // The overview counts both expired batches and those due within seven days as needing attention.
    String sections(Map<String, String> q, LocalDate effectiveDate) {
        String selection = q.getOrDefault("section", "");
        List<Inventory.Batch> all = inventory.ordered();
        if (!selection.isEmpty()) {
            Inventory.Section s;
            try {
                s = Inventory.Section.valueOf(selection);
            } catch (IllegalArgumentException e) {
                return heading(
                        "Section not found",
                        "Choose a valid section.",
                        btn("/?tab=sections", "Back"));
            }
            List<Inventory.Batch> rows = all.stream().filter(b -> b.section() == s).toList();
            StringBuilder x =
                    new StringBuilder(
                            heading(
                                    s.label,
                                    "Section "
                                            + s.name()
                                            + " · "
                                            + s.storage
                                            + " · 5 catalog products",
                                    btn("/?tab=sections", "All sections")));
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
                    + table(rows, true, effectiveDate)
                    + "</section>";
        }
        StringBuilder x =
                new StringBuilder(
                        heading(
                                "Sections",
                                "Six perishable categories and their storage locations.",
                                ""));
        x.append("<div class='section-grid'>");
        for (Inventory.Section s : Inventory.Section.values()) {
            List<Inventory.Batch> rows = all.stream().filter(b -> b.section() == s).toList();
            long urgent = rows.stream().filter(b -> days(b, effectiveDate) <= 7).count();
            x.append(
                    "<a class='panel section-card' href='/?tab=sections&section="
                            + s.name()
                            + "'><div class='section-card-top'>"
                            + icon(s)
                            + "<span class='muted'>Section "
                            + s.name()
                            + "</span></div><h2>"
                            + esc(s.label)
                            + "</h2><p>"
                            + esc(String.join(", ", s.products))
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

    // Limit alerts to expired batches and those due from today through seven days ahead.
    // Count both groups before applying the selected filter so the filter totals stay consistent.
    String alerts(Map<String, String> q, LocalDate effectiveDate) {
        String f = q.getOrDefault("filter", "");
        if (!List.of("", "soon", "expired").contains(f))
            f = "";
        final String filter = f;
        List<Inventory.Batch> all = inventory.ordered();
        long
                soon =
                        all.stream()
                                .filter(
                                        b ->
                                                days(b, effectiveDate) >= 0
                                                        && days(b, effectiveDate) <= 7)
                                .count(),
                expired = all.stream().filter(b -> days(b, effectiveDate) < 0).count();
        List<Inventory.Batch> rows =
                all.stream()
                        .filter(
                                b ->
                                        days(b, effectiveDate) <= 7
                                                && matches(b, "", "", filter, effectiveDate))
                        .toList();
        return heading(
                        "Alerts",
                        "Review expired batches and those expiring in the next seven days.",
                        "")
                + "<div class='pills'>"
                + pill("", "All (" + (soon + expired) + ")", f)
                + pill("soon", "Expiring soon (" + soon + ")", f)
                + pill("expired", "Expired (" + expired + ")", f)
                + "</div><section class='panel'>"
                + table(rows, true, effectiveDate)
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

    // Convert a saved batch to the same string fields used by the add and edit form.
    static Map<String, String> toMap(Inventory.Batch b) {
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

    static String hidden(String name, String value) {
        return "<input type='hidden' name='" + name + "' value='" + esc(value) + "'>";
    }

    // Share one form for creating, editing, and retrying a batch after a validation error.
    // Edits keep the existing batch ID, and the return tab decides where the operator goes afterward.
    static String form(Map<String, String> p, String action, String back) {
        boolean edit = action.equals("edit");
        StringBuilder x =
                new StringBuilder(
                        heading(
                                edit ? "Edit batch" : "Add batch",
                                "Each batch is one independent Min-Heap node.",
                                btn(returnUrl(back), "Back")));
        x.append(
                "<section class='panel form-panel'><form method='post' action='/action'>"
                        + hidden("token", TOKEN)
                        + hidden("action", action)
                        + hidden("back", back)
                        + "<div class='form-grid'><label>Batch ID<input name='id' required maxlength='30' pattern='[A-Za-z0-9\\-]+' placeholder='e.g. A-031' value='"
                        + esc(p.getOrDefault("id", ""))
                        + "' "
                        + (edit ? "readonly" : "")
                        + "></label><label>Product<select name='product' required><option value=''>Choose product</option>");
        for (Inventory.Section s : Inventory.Section.values()) {
            x.append("<optgroup label='" + esc(s.label) + "'>");
            for (String product : s.products)
                x.append(option(product, product, p.getOrDefault("product", "")));
            x.append("</optgroup>");
        }
        x.append(
                "</select></label><label>Quantity<input name='quantity' type='number' min='1' max='1000000' required value='"
                        + esc(p.getOrDefault("quantity", ""))
                        + "'></label><label>Expiration date<input name='expires' type='date' required value='"
                        + esc(p.getOrDefault("expires", LocalDate.now().plusDays(1).toString()))
                        + "'></label><label>Storage shelf<select name='shelf' required><option value=''>Choose matching section shelf</option>");
        for (Inventory.Section s : Inventory.Section.values()) {
            x.append("<optgroup label='" + esc(s.label) + "'>");
            for (int i = 1; i <= 3; i++)
                x.append(option(s.name() + i, s.name() + i, p.getOrDefault("shelf", "")));
            x.append("</optgroup>");
        }
        x.append(
                "</select><small>Must belong to the product's section.</small></label><label>Date source<select name='estimated'>"
                        + option("no", "Printed expiration date", p.getOrDefault("estimated", "no"))
                        + option(
                                "yes",
                                "Staff-estimated spoilage date",
                                p.getOrDefault("estimated", "no"))
                        + "</select></label></div><div class='form-actions'><button type='submit'>"
                        + (edit ? "Save changes" : "Add batch")
                        + "</button><a class='subtle' href='"
                        + returnUrl(back)
                        + "'>Cancel</a></div></form></section>");
        return x.toString();
    }

    // Show the specific batch before accepting a removal.
    // A minimum-removal form passes the expected root ID back to the action handler.
    static String confirm(
            Inventory.Batch b, boolean minimum, String back, LocalDate effectiveDate) {
        return heading(
                        minimum ? "Remove minimum" : "Remove batch",
                        "Confirm that this batch has been sold, discarded or otherwise removed from stock.",
                        btn(returnUrl(back), "Cancel"))
                + "<section class='panel form-panel'><div class='product-cell'>"
                + icon(b.section())
                + "<div><h2>"
                + esc(b.product())
                + "</h2><p>"
                + b.id()
                + " · "
                + place(b)
                + " · "
                + b.quantity()
                + " units</p>"
                + status(b, effectiveDate)
                + "</div></div><p class='muted'>This permanently removes the batch and restores the Min-Heap property. It does not just dismiss an alert.</p><form method='post' action='/action'>"
                + hidden("token", TOKEN)
                + hidden("action", minimum ? "removeMin" : "remove")
                + hidden("back", back)
                + hidden("id", b.id())
                + "<button class='danger' type='submit'>Confirm removal</button></form></section>";
    }

    private static final String LIVE_HEAP_URL = "/?tab=heap&view=live";

    // Heap forms return to the live view, where the operator can see the result of an inventory change.
    private static String returnUrl(String tab) {
        return tab.equals("heap") ? LIVE_HEAP_URL : "/?tab=" + tab;
    }

    // The default heap tab demonstrates expiration changes against a simulated date.
    // The live view shows the actual heap and provides controls for changing inventory.
    String heap(Map<String, String> q, LocalDate effectiveDate) {
        String mode = q.getOrDefault("mode", "");
        if (mode.equals("add"))
            return form(Map.of(), "add", "heap");
        if (mode.equals("removeMin") && inventory.peek() != null) {
            return confirm(inventory.peek(), true, "heap", effectiveDate);
        }
        String search = q.getOrDefault("q", "").trim();
        if ("live".equals(q.get("view"))) {
            return heading(
                            "Live Min-Heap",
                            "Changes made here affect inventory.",
                            btn("/?tab=heap", "Open demo clock"))
                    + heapView(effectiveDate, search, mode, "", false);
        }

        String clock;
        try {
            clock = demoClock(effectiveDate);
        } catch (DateTimeException ex) {
            return heading(
                    "Min-Heap",
                    "The effective date is outside the clock's supported range.",
                    btn("/?tab=heap&demoDate=today", "Reset to today"));
        }
        return heading(
                        "Min-Heap",
                        "Advance the effective date for the app.",
                        btn(LIVE_HEAP_URL, "Open live heap"))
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
                + date.format(DATE)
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
        List<Inventory.Batch> nodes = inventory.nodes();
        // Build the demo heap from a snapshot of batches due on or after the effective date.
        if (demo) {
            List<Inventory.Batch> remaining =
                    nodes.stream()
                            .filter(batch -> !batch.expires().isBefore(effectiveDate))
                            .toList();
            nodes = new Inventory.MinHeap<>(Inventory.PRIORITY, remaining).snapshot();
        }
        // Search the exact array being rendered so the reported index matches the demo or live view.
        // Batch IDs can occur anywhere because the heap is ordered primarily by expiration date.
        Inventory.Batch root = nodes.isEmpty() ? null : nodes.get(0);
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
                    .append(icon(root.section()))
                    .append("<div class='grow'><small>ROOT · EARLIEST EXPIRATION</small><h2>")
                    .append(esc(root.product()))
                    .append("</h2><span>")
                    .append(root.id())
                    .append(" · ")
                    .append(date(root))
                    .append(" · ")
                    .append(place(root))
                    .append("</span></div>")
                    .append(status(root, effectiveDate))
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
        String heapUrl = demo ? "/?tab=heap" : LIVE_HEAP_URL;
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
                .append(esc(heapUrl + "&mode=peek"))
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
                                            + esc(root.product())
                                            + " ("
                                            + root.id()
                                            + "). No nodes moved.")
                    .append("</p>");
        }
        view.append("<form method='get' class='heap-search'>").append(hidden("tab", "heap"));
        if (!demo)
            view.append(hidden("view", "live"));
        view.append("<label>Search by batch ID<input name='q' placeholder='e.g. A-001' value='")
                .append(esc(search))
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
            Inventory.Batch batch = nodes.get(i);
            view.append("<div class='array-item ")
                    .append(i == found ? "found" : "")
                    .append("'><small>Index ")
                    .append(i)
                    .append("</small>")
                    .append(icon(batch.section()))
                    .append("<strong>")
                    .append(batch.id())
                    .append("</strong><span>")
                    .append(batch.expires().format(HEAP_DATE))
                    .append("</span>");
            if (demo && batch.expires().equals(effectiveDate))
                view.append(status(0));
            view.append("</div>");
        }
        return view.append("</div></section></div>").toString();
    }

    private static final DateTimeFormatter HEAP_DATE = DateTimeFormatter.ofPattern("MMM d");

    // Limit the tree drawing to four levels for readability. The array panel lists every node.
    // Use heap indices for parent links and stable batch IDs to match nodes during animation.
    private static void appendHeapTree(
            StringBuilder view, List<Inventory.Batch> nodes, int found, LocalDate demoDate) {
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
            Inventory.Batch batch = nodes.get(i);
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
                    .append(esc(batch.id() + " · " + batch.product() + " · " + batch.expires()))
                    .append("'>")
                    .append(icon(batch.section()))
                    .append("<div><strong>")
                    .append(esc(batch.product()))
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

    // The clock fetches the updated page, then replaces the heap fragment and effective-date header.
    // The script matches batch IDs to slide retained nodes and fade arrivals or departures
    // unless reduced motion is enabled. It restores focus and announces the updated date.
    private static final String HEAP_SCRIPT =
            """
        const status = document.querySelector('#heap-clock-status');
        const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
        let request;

        function replaceHeap(next) {
            const current = document.querySelector('#heap-view');
            const previous = new Map();
            const scrollLeft = current.querySelector('.tree-scroll')?.scrollLeft ?? 0;
            if (!reducedMotion.matches) {
                for (const node of current.querySelectorAll('[data-batch-id]')) {
                    previous.set(node.dataset.batchId, {node, bounds: node.getBoundingClientRect()});
                }
            }
            current.replaceWith(next);
            const scroller = next.querySelector('.tree-scroll');
            if (scroller) scroller.scrollLeft = scrollLeft;
            if (reducedMotion.matches) return;

            const timing = {duration: 220, easing: 'ease-out'};
            for (const node of next.querySelectorAll('[data-batch-id]')) {
                const old = previous.get(node.dataset.batchId);
                previous.delete(node.dataset.batchId);
                if (old) {
                    const bounds = node.getBoundingClientRect();
                    const x = old.bounds.left - bounds.left;
                    const y = old.bounds.top - bounds.top;
                    node.animate([
                        {transform: `translate(calc(-50% + ${x}px), calc(-50% + ${y}px))`},
                        {transform: 'translate(-50%, -50%)'}
                    ], timing);
                } else {
                    node.animate([{opacity: 0}, {opacity: 1}], timing);
                }
            }
            for (const {node, bounds} of previous.values()) {
                const ghost = node.cloneNode(true);
                ghost.removeAttribute('data-batch-id');
                ghost.setAttribute('aria-hidden', 'true');
                Object.assign(ghost.style, {
                    position: 'fixed', transform: 'none', pointerEvents: 'none',
                    left: `${bounds.left}px`, top: `${bounds.top}px`, width: `${bounds.width}px`
                });
                document.body.append(ghost);
                const fade = ghost.animate([{opacity: 1}, {opacity: 0}], timing);
                fade.finished.then(() => ghost.remove(), () => ghost.remove());
            }
        }

        async function loadHeap(url, controlId) {
            request?.abort();
            const controller = new AbortController();
            request = controller;
            const current = document.querySelector('#heap-view');
            current.setAttribute('aria-busy', 'true');
            try {
                const response = await fetch(url, {signal: controller.signal, cache: 'no-store'});
                if (!response.ok) throw new Error('Unable to load heap');
                const html = new DOMParser().parseFromString(await response.text(), 'text/html');
                const next = html.querySelector('#heap-view');
                const dateHeader = html.querySelector('#effective-date');
                if (!next || !dateHeader) throw new Error('Missing heap view');
                if (controller.signal.aborted) return;

                const restoreFocus = document.activeElement?.id === controlId;
                replaceHeap(next);
                if (restoreFocus) document.getElementById(controlId)?.focus({preventScroll: true});
                document.querySelector('#effective-date').replaceWith(dateHeader);
                if (response.url !== location.href) history.replaceState(null, '', response.url);
                const date = next.querySelector('#demo-date').textContent;
                const summary = next.querySelector('.empty') ?? next.querySelector('#heap-node-count');
                status.textContent = `Demo date: ${date} · ${summary.textContent}`;
            } catch {
                if (controller.signal.aborted) return;
                location.assign(url);
            } finally {
                if (request === controller) current.removeAttribute('aria-busy');
            }
        }

        document.addEventListener('click', event => {
            const control = event.target.closest('[data-clock-control]');
            if (!control || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
            event.preventDefault();
            loadHeap(new URL(control.href), control.id);
        });
        window.addEventListener('pageshow', event => {
            if (event.persisted) location.reload();
        });
        """;

    // Shared styles cover layout, status colors, and responsive sizing.
    // Heap classes distinguish the minimum, a search result, and batches due on the demo date.
    static final String CSS =
            """
        /* Theme colors and design tokens */
        :root {
            --ink: #18251f;
            --muted: #637269;
            --green: #24764b;
            --green-dark: #195c39;
            --line: #e1e9e3;
            --bg: #f7f9f7;
            --white: #fff;
            --sidebar: #f0f6f0;
        }

        /* Base styles and accessibility */
        * {
            box-sizing: border-box;
        }

        body {
            margin: 0;
            color: var(--ink);
            background: var(--bg);
            font: 15px/1.5 system-ui,-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;
            display: flex;
            min-height: 100vh;
        }

        a {
            color: var(--green);
            text-decoration: none;
        }

        a:hover {
            text-decoration: underline;
        }

        a:focus-visible,button:focus-visible,input:focus-visible,select:focus-visible {
            outline: 3px solid #86c6a0;
            outline-offset: 2px;
        }

        /* Sidebar and navigation */
        aside {
            position: sticky;
            top: 0;
            height: 100vh;
            width: 224px;
            flex: 0 0 224px;
            background: var(--sidebar);
            border-right: 1px solid var(--line);
            padding: 30px 16px;
            display: flex;
            flex-direction: column;
        }

        .brand {
            display: flex;
            align-items: center;
            gap: 10px;
            color: var(--green-dark);
            font-size: 23px;
            font-weight: 750;
            letter-spacing: -.8px;
            margin: 0 6px 44px;
        }

        .brand svg {
            width: 36px;
            height: 36px;
            flex: none;
        }

        .brand small {
            display: block;
            color: var(--muted);
            font-size: 11px;
            font-weight: 500;
            letter-spacing: .1px;
        }

        .brand:hover {
            text-decoration: none;
        }

        nav {
            display: grid;
            gap: 7px;
        }

        .nav {
            display: flex;
            align-items: center;
            gap: 12px;
            padding: 12px 14px;
            border-radius: 9px;
            color: #45564b;
            font-weight: 550;
        }

        .nav:hover {
            background: #e3eee5;
            text-decoration: none;
        }

        .nav.active {
            background: #dceee0;
            color: #17643a;
            font-weight: 700;
        }

        .nav-icon {
            width: 21px;
            height: 21px;
            flex: none;
        }

        .aside-foot {
            margin-top: auto;
            padding: 18px 10px;
            color: #6c7d71;
            font-size: 11px;
            letter-spacing: 1px;
        }

        .aside-foot span {
            letter-spacing: 0;
            color: #344b3b;
            font-size: 13px;
        }

        /* Main content and header */
        main {
            min-width: 0;
            flex: 1;
        }

        header {
            height: 65px;
            padding: 0 34px;
            display: flex;
            align-items: center;
            gap: 22px;
            background: white;
            border-bottom: 1px solid var(--line);
            font-size: 13px;
        }

        header .date {
            margin-left: auto;
            color: var(--muted);
        }

        .operator {
            font-weight: 600;
            border-left: 1px solid var(--line);
            padding-left: 20px;
        }

        .content {
            max-width: 1500px;
            margin: auto;
            padding: 32px 34px 48px;
        }

        /* Page headings and typography */
        .heading {
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 16px;
            margin-bottom: 26px;
        }

        .heading h1 {
            font-size: 32px;
            letter-spacing: -1.3px;
            line-height: 1.2;
            margin: 0 0 7px;
            font-weight: 750;
        }

        .heading p {
            margin: 0;
            color: var(--muted);
        }

        h2 {
            font-size: 18px;
            line-height: 1.3;
            margin: 0;
            letter-spacing: -.35px;
        }

        p {
            margin: 10px 0;
        }

        /* Buttons and shared helpers */
        button,.button {
            display: inline-flex;
            align-items: center;
            justify-content: center;
            gap: 7px;
            border: 0;
            border-radius: 8px;
            background: var(--green);
            color: white;
            min-height: 42px;
            padding: 10px 17px;
            font: 600 14px system-ui;
            cursor: pointer;
            white-space: nowrap;
        }

        button:hover,.button:hover {
            background: var(--green-dark);
            text-decoration: none;
        }

        button.danger {
            background: #a43737;
        }

        .muted {
            color: var(--muted);
        }

        .small,small {
            font-size: 12px;
        }

        /* Dashboard statistics */
        .stats {
            display: grid;
            grid-template-columns: repeat(4,minmax(0,1fr));
            gap: 15px;
            margin-bottom: 22px;
        }

        .stat {
            padding: 18px 20px;
            border: 1px solid var(--line);
            background: white;
            border-radius: 12px;
            min-height: 100px;
        }

        .stat span {
            display: block;
            font-size: 13px;
            color: var(--muted);
        }

        .stat strong {
            display: block;
            color: #235e3d;
            font-size: 32px;
            line-height: 1.2;
            margin-top: 7px;
            font-weight: 730;
        }

        .stat.yellow {
            background: #fffbf1;
            border-color: #f1e8d3;
        }

        .stat.yellow strong {
            color: #95610d;
        }

        .stat.red {
            background: #fdf6f6;
            border-color: #f2e1e1;
        }

        .stat.red strong {
            color: #a54141;
        }

        /* Shared panels and cards */
        .panel {
            background: white;
            border: 1px solid var(--line);
            border-radius: 12px;
            padding: 20px;
            min-width: 0;
            margin-bottom: 18px;
        }

        .panel-heading {
            display: flex;
            justify-content: space-between;
            align-items: center;
            gap: 12px;
            margin-bottom: 18px;
        }

        .panel-heading a,.panel-heading .muted {
            font-size: 12px;
        }

        /* Dashboard and priority product */
        .dashboard-grid {
            display: grid;
            grid-template-columns: 1.2fr 1fr;
            gap: 18px;
        }

        .priority {
            background: #fcfefc;
            border-color: #d9e8dc;
        }

        .priority-inner {
            display: flex;
            align-items: center;
            gap: 24px;
            padding: 8px 0 15px;
        }

        /* Reusable section icons */
        .section-icon {
            width: 38px;
            height: 38px;
            display: inline-flex;
            align-items: center;
            justify-content: center;
            border-radius: 9px;
            flex: none;
        }

        .section-icon img {
            width: 75%;
            height: 75%;
        }

        .hero-icon .section-icon {
            width: 124px;
            height: 124px;
            border-radius: 20px;
        }

        .product-title {
            font-size: 24px;
            line-height: 1.2;
            margin-bottom: 9px;
        }

        /* Expiration status indicators */
        .status {
            display: inline-flex;
            align-items: center;
            white-space: nowrap;
            padding: 4px 9px;
            border-radius: 6px;
            font-size: 12px;
            font-weight: 650;
        }

        .status.warn {
            background: #fff2d8;
            color: #8c5a0c;
        }

        .status.one-day {
            background: #fce8e8;
            color: #a32c31;
        }

        .status.expired,.notice.expired {
            background: #f0f1f2;
            color: #49525a;
            border-color: #dde0e3;
        }

        .status.good {
            background: #e8f3e9;
            color: #286b3e;
        }

        /* Product details and upcoming batches */
        dl {
            display: grid;
            grid-template-columns: auto 1fr;
            gap: 5px 16px;
            font-size: 13px;
            margin: 15px 0 0;
        }

        dt {
            color: var(--muted);
        }

        dd {
            margin: 0;
            font-weight: 550;
        }

        .panel-footer {
            padding-top: 13px;
            border-top: 1px solid var(--line);
            display: flex;
            justify-content: flex-end;
        }

        .list-row {
            display: flex;
            gap: 11px;
            align-items: center;
            padding: 13px 0;
            border-bottom: 1px solid var(--line);
        }

        .list-row:last-child {
            border-bottom: 0;
        }

        .list-row strong,.product-cell strong {
            display: block;
            font-size: 14px;
        }

        .list-row small,.product-cell small {
            display: block;
            color: var(--muted);
        }

        .grow {
            flex: 1;
            min-width: 0;
        }

        /* Store sections and shelves */
        .mini-sections {
            display: grid;
            grid-template-columns: repeat(6,1fr);
            gap: 10px;
        }

        .mini-sections a {
            display: flex;
            flex-direction: column;
            align-items: center;
            gap: 6px;
            border: 1px solid var(--line);
            border-radius: 10px;
            padding: 14px 6px;
            color: var(--ink);
            text-align: center;
            font-size: 12px;
            font-weight: 600;
        }

        .mini-sections small {
            font-weight: 400;
            color: var(--muted);
        }

        .section-grid {
            display: grid;
            grid-template-columns: repeat(3,minmax(0,1fr));
            gap: 18px;
        }

        .section-card {
            display: block;
            color: var(--ink);
            margin: 0;
            padding: 23px;
            transition: border-color .15s;
        }

        .section-card:hover {
            border-color: #79ab87;
            text-decoration: none;
        }

        .section-card-top {
            display: flex;
            justify-content: space-between;
            align-items: center;
            margin-bottom: 16px;
        }

        .section-card-top .section-icon {
            width: 62px;
            height: 62px;
        }

        .section-card p {
            color: var(--muted);
            font-size: 13px;
            min-height: 42px;
        }

        .section-meta {
            border-top: 1px solid var(--line);
            padding-top: 15px;
            display: flex;
            flex-wrap: wrap;
            justify-content: space-between;
            gap: 8px;
            font-size: 12px;
        }

        .urgent {
            color: #986313;
            font-weight: 650;
        }

        .shelf-grid {
            display: grid;
            grid-template-columns: repeat(3,1fr);
            gap: 15px;
        }

        .shelf {
            display: flex;
            flex-direction: column;
        }

        .shelf span {
            color: var(--muted);
        }

        /* Inventory filters and inputs */
        .filters {
            display: flex;
            align-items: end;
            gap: 12px;
            margin-bottom: 21px;
            flex-wrap: wrap;
        }

        .filters label {
            min-width: 145px;
        }

        .filters label.grow {
            min-width: 210px;
        }

        label {
            display: flex;
            flex-direction: column;
            gap: 7px;
            font-size: 13px;
            font-weight: 650;
        }

        label small {
            font-weight: 400;
            color: var(--muted);
        }

        input,select {
            width: 100%;
            height: 42px;
            border: 1px solid #d8e2da;
            border-radius: 7px;
            padding: 9px 12px;
            background: #fff;
            color: var(--ink);
            font: 14px system-ui;
        }

        input[readonly] {
            background: #f0f3f0;
            color: var(--muted);
        }

        .subtle {
            display: inline-flex;
            align-items: center;
            min-height: 42px;
            font-size: 13px;
            font-weight: 600;
        }

        /* Inventory tables */
        .table-wrap {
            overflow-x: auto;
        }

        table {
            border-collapse: collapse;
            width: 100%;
            text-align: left;
            white-space: nowrap;
            font-size: 13px;
        }

        thead {
            background: #f0f5f1;
            color: #45574b;
        }

        th {
            font-weight: 650;
            padding: 12px 10px;
        }

        td {
            border-bottom: 1px solid #edf0ed;
            padding: 12px 10px;
        }

        tr:last-child td {
            border-bottom: 0;
        }

        .product-cell {
            display: flex;
            align-items: center;
            gap: 10px;
        }

        .actions a {
            font-weight: 600;
            font-size: 12px;
            margin-right: 9px;
        }

        .danger-text {
            color: #a43737!important;
        }

        .table-footer {
            font-size: 12px;
            color: var(--muted);
            padding-top: 14px;
            border-top: 1px solid var(--line);
        }

        .empty {
            padding: 30px;
            color: var(--muted);
            text-align: center;
        }

        /* Feedback messages and forms */
        .notice {
            border: 1px solid #cee5d3;
            background: #eef7ef;
            color: #285d39;
            padding: 13px 16px;
            border-radius: 9px;
            margin: 0 0 18px;
            font-size: 13px;
        }

        .notice.error {
            border-color: #f1c8c8;
            background: #fff0f0;
            color: #8f2929;
        }

        .notice.caution {
            border-color: #eddcb3;
            background: #fff8e7;
            color: #80580c;
        }

        .notice a {
            font-weight: 650;
        }

        .form-panel {
            max-width: 800px;
            padding: 26px;
        }

        .form-grid {
            display: grid;
            grid-template-columns: 1fr 1fr;
            gap: 22px;
        }

        .form-actions {
            display: flex;
            gap: 17px;
            border-top: 1px solid var(--line);
            padding-top: 20px;
            margin-top: 24px;
        }

        /* Alert filters */
        .pills {
            display: flex;
            gap: 9px;
            flex-wrap: wrap;
            margin-bottom: 18px;
        }

        .pill {
            border: 1px solid var(--line);
            background: white;
            color: #45574b;
            padding: 8px 15px;
            border-radius: 8px;
            font-size: 13px;
            font-weight: 600;
        }

        .pill.selected {
            background: #dceee0;
            color: #17643a;
            border-color: #cae2d0;
        }

        /* Min-Heap root and tree visualization */
        .root-banner {
            display: flex;
            align-items: center;
            gap: 16px;
            background: #f3f9f3;
        }

        .root-banner .section-icon {
            width: 64px;
            height: 64px;
        }

        .root-banner small {
            font-size: 10px;
            letter-spacing: 1px;
            color: #53775d;
            font-weight: 700;
        }

        .root-banner h2 {
            font-size: 24px;
            margin: 3px 0;
        }

        .root-banner .grow>span {
            font-size: 13px;
            color: var(--muted);
        }

        .heap-grid {
            display: grid;
            grid-template-columns: minmax(0,1fr) 260px;
            gap: 18px;
        }

        .tree-scroll {
            overflow-x: auto;
        }

        .tree {
            position: relative;
            min-width: 800px;
            margin: 5px auto;
        }

        .tree-lines {
            position: absolute;
            inset: 0;
            width: 100%;
            height: 100%;
            pointer-events: none;
        }

        .tree-lines line {
            stroke: #a8bbaa;
            stroke-width: 1.6;
        }

        .node {
            position: absolute;
            transform: translate(-50%,-50%);
            width: 96px;
            min-height: 55px;
            padding: 5px 4px;
            border-radius: 8px;
            border: 1px solid #cdded0;
            background: #f7faf7;
            text-align: center;
            display: flex;
            flex-direction: column;
            align-items: center;
            gap: 2px;
        }

        .node .section-icon {
            width: 24px;
            height: 24px;
            border-radius: 5px;
        }

        .node strong {
            display: block;
            font-size: 10px;
            line-height: 1.2;
            max-width: 88px;
            overflow-wrap: anywhere;
        }

        .node small {
            display: block;
            font-size: 9px;
            color: var(--muted);
        }

        .node.root {
            background: #dff0e1;
            border: 2px solid #4a9a62;
        }

        .found {
            outline: 2px solid #d69a2d!important;
            outline-offset: 1px;
        }

        /* Heap operations and search */
        .operations h2 {
            margin-bottom: 16px;
        }

        .operation {
            display: block;
            background: #f1f6f1;
            border: 1px solid #e3ebe3;
            border-radius: 9px;
            padding: 13px;
            margin: 9px 0;
        }

        .operation strong,.operation small {
            display: block;
        }

        .operation small {
            color: var(--muted);
            margin-top: 2px;
        }

        .heap-search {
            display: flex;
            flex-direction: column;
            gap: 10px;
            margin-top: 18px;
        }

        .operations .notice {
            margin: 12px 0 0;
        }

        /* Internal heap array */
        .array {
            display: flex;
            flex-wrap: wrap;
            gap: 8px;
        }

        .array-item {
            border: 1px solid var(--line);
            border-radius: 8px;
            padding: 8px;
            min-width: 76px;
            text-align: center;
            display: flex;
            flex-direction: column;
            align-items: center;
            gap: 4px;
            font-size: 12px;
        }

        .array-item small {
            color: var(--muted);
            font-size: 10px;
        }

        .array-item .section-icon {
            width: 25px;
            height: 25px;
            border-radius: 5px;
        }

        /* Demo clock and accessibility */
        .clock-controls {
            display: flex;
            flex-wrap: wrap;
            align-items: center;
            gap: 10px;
        }

        .node.due-today {
            background: #fff2d8;
            border: 2px solid #b37b21;
        }

        .node .due-label {
            color: #80580c;
            font-weight: 700;
        }

        .visually-hidden {
            position: absolute;
            width: 1px;
            height: 1px;
            overflow: hidden;
            clip-path: inset(50%);
            white-space: nowrap;
        }

        /* Tablet layout */
        @media(max-width:1120px) {
            aside {
                width: 190px;
                flex-basis: 190px;
                padding-inline: 12px;
            }

            .content {
                padding: 25px 22px;
            }

            .dashboard-grid,.heap-grid {
                grid-template-columns: 1fr;
            }

            .operations {
                display: block;
            }

            .section-grid {
                grid-template-columns: repeat(2,minmax(0,1fr));
            }

            .hero-icon .section-icon {
                width: 100px;
                height: 100px;
            }
        }

        /* Mobile layout */
        @media(max-width:680px) {
            body {
                display: block;
            }

            aside {
                width: 100%;
                height: auto;
                position: static;
                padding: 13px;
            }

            .brand {
                margin: 0 0 12px;
                font-size: 20px;
            }

            nav {
                display: flex;
                overflow: auto;
                gap: 3px;
            }

            .nav {
                font-size: 12px;
                padding: 9px;
                white-space: nowrap;
                gap: 5px;
            }

            .nav-icon {
                width: 16px;
                height: 16px;
            }

            .aside-foot {
                display: none;
            }

            header {
                height: 48px;
                padding: 0 14px;
                gap: 10px;
                font-size: 11px;
            }

            .operator {
                padding-left: 8px;
            }

            .content {
                padding: 20px 12px;
            }

            .heading {
                align-items: flex-start;
                flex-wrap: wrap;
            }

            .heading h1 {
                font-size: 27px;
            }

            .stats {
                grid-template-columns: repeat(2,1fr);
                gap: 9px;
            }

            .stat {
                padding: 12px;
            }

            .panel {
                padding: 14px;
            }

            .mini-sections {
                grid-template-columns: repeat(3,1fr);
            }

            .section-grid,.form-grid {
                grid-template-columns: 1fr;
            }

            .hero-icon .section-icon {
                width: 72px;
                height: 72px;
            }

            .priority-inner {
                gap: 13px;
            }

            .product-title {
                font-size: 20px;
            }

            .root-banner {
                flex-wrap: wrap;
            }

            .shelf-grid {
                gap: 6px;
            }

            .filters label {
                flex: 1;
            }

            .table-wrap {
                max-width: 100%;
            }
        }
        """;
}
