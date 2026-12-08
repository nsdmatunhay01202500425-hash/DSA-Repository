package app;

import model.Batch;
import model.Section;
import service.Inventory;
import ui.PageView;
import ui.components.BatchForms;
import ui.components.PageLayout;
import ui.components.UiComponents;
import ui.views.AlertsView;
import ui.views.DashboardView;
import ui.views.HeapView;
import ui.views.InventoryView;
import ui.views.SectionsView;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** HTTP routing, validated actions and the session demo date. */
final class RequestHandler implements HttpHandler {
    private final String TOKEN = UUID.randomUUID().toString();
    private static final String DEMO_DATE_COOKIE = "freshtrackDemoDate";
    private final Inventory inventory;
    private final BatchForms forms;
    private final Map<String, PageView> views;

    RequestHandler(Inventory inventory) {
        this.inventory = Objects.requireNonNull(inventory);
        this.forms = new BatchForms(TOKEN);
        this.views = Map.of(
                "dashboard", new DashboardView(inventory),
                "inventory", new InventoryView(inventory, forms),
                "sections", new SectionsView(inventory),
                "heap", new HeapView(inventory, forms),
                "alerts", new AlertsView(inventory));
    }

    // Serialize requests so a page cannot read the shared inventory midway through an update.
    @Override
    public synchronized void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = params(ex.getRequestURI().getRawQuery());

            // Serve the bundled web assets before reading the demo date or routing a page.
            if (path.equals("/style.css")) {
                sendStylesheet(ex);
                return;
            }
            if (path.equals("/heap.js")) {
                sendAsset(ex, "/assets/js/heap.js", "text/javascript");
                return;
            }
            if (path.startsWith(WebAssets.ICON_DIRECTORY)) {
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
                    redirect(ex, UiComponents.returnUrl(back) + "&notice=" + url(message));
                // Show validation feedback and reuse the submitted fields for add and edit forms.
                } catch (IllegalArgumentException | DateTimeException e) {
                    send(
                            ex,
                            400,
                            "text/html",
                            PageLayout.page(
                                    back,
                                    effectiveDate,
                                    "<div class='notice error'>"
                                            + UiComponents.esc(e.getMessage())
                                            + "</div>"
                                            + (action.equals("add") || action.equals("edit")
                                                    ? forms.form(p, action, back)
                                                    : "<a class='button' href='"
                                                            + UiComponents.returnUrl(back)
                                                            + "'>Return</a>")));
                } catch (IOException e) {
                    send(
                            ex,
                            500,
                            "text/html",
                            PageLayout.page(
                                    back,
                                    effectiveDate,
                                    "<div class='notice error'>Unable to save inventory. Your changes were not applied.</div><a class='button' href='"
                                            + UiComponents.returnUrl(back)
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
            String content = views.get(tab).render(q, effectiveDate);
            String notice = q.getOrDefault("notice", "");
            send(
                    ex,
                    200,
                    "text/html",
                    PageLayout.page(
                            tab,
                            effectiveDate,
                            (notice.isBlank()
                                            ? ""
                                            : "<div class='notice' role='status'>"
                                                    + UiComponents.esc(notice)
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
    static Batch batch(Map<String, String> p, String id) {
        return new Batch(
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
        boolean knownIcon = Arrays.stream(Section.values())
                .anyMatch(section -> path.equals(WebAssets.ICON_DIRECTORY + section.iconFile()));
        if (!knownIcon) {
            send(ex, 404, "text/plain", "Not found");
            return;
        }

        sendAsset(ex, path, "image/svg+xml");
    }

    private static void sendAsset(HttpExchange ex, String resource, String mime)
            throws IOException {
        String content = WebAssets.read(resource);
        if (content == null) {
            send(ex, 404, "text/plain", "Not found");
        } else {
            send(ex, 200, mime, content);
        }
    }

    private static void sendStylesheet(HttpExchange ex) throws IOException {
        String content = WebAssets.stylesheet();
        if (content == null) {
            send(ex, 404, "text/plain", "Not found");
        } else {
            send(ex, 200, "text/css", content);
        }
    }
}
