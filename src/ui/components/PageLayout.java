package ui.components;


import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Shared sidebar, navigation, header and page shell. */
public final class PageLayout {
    private PageLayout() {}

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
    public static String page(String tab, LocalDate effectiveDate, String content) {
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
                + effectiveDate.format(UiComponents.DATE)
                + "</time></span><span class='operator'>Store operator</span></header><div class='content'>"
                + content
                + "</div></main></body></html>";
    }
}
