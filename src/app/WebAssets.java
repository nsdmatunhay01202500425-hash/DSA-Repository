package app;


import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loads UI assets from the packaged JAR or local source checkout. */
public final class WebAssets {
    public static final String ICON_DIRECTORY = "/assets/icons/";

    private WebAssets() {}

    static String read(String resource) throws IOException {
        try (InputStream stream = WebAssets.class.getResourceAsStream(resource)) {
            if (stream != null) {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        // Direct Java launches in VS Code may not copy non-Java assets.
        Path local = Path.of("src", resource.substring(1));
        return Files.isRegularFile(local)
                ? Files.readString(local, StandardCharsets.UTF_8)
                : null;
    }

    // Assemble the original cascade order while keeping each stylesheet easy to locate.
    private static final String[] STYLE_FILES = {
        "base.css", "layout.css", "dashboard.css", "sections.css", "inventory.css",
        "forms.css", "alerts.css", "heap.css", "responsive.css"
    };

    static String stylesheet() throws IOException {
        StringBuilder css = new StringBuilder();
        for (String file : STYLE_FILES) {
            String part = read("/assets/css/" + file);
            if (part == null) return null;
            css.append(part).append('\n');
        }
        return css.toString();
    }
}
