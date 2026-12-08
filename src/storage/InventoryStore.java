package storage;

import model.Batch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;

/** Local JSON persistence, independent of heap and UI logic. */
public final class InventoryStore {
    private final Path file;

    public InventoryStore(Path file) {
        this.file = Objects.requireNonNull(file);
    }

    public boolean exists() {
        return Files.exists(file);
    }

    private static final Pattern ITEM =
            Pattern.compile(
                    "\\{\\s*\"id\":\s*\"([A-Z0-9-]+)\",\\s*\"product\":\s*\"([^\"]+)\",\\s*\"quantity\":\s*(\\d+),\\s*\"expires\":\s*\"([0-9-]+)\",\\s*\"shelf\":\s*\"([A-F][1-3])\",\\s*\"estimated\":\s*(true|false)\\s*\\}");

    public List<Batch> load() throws IOException {
        String raw = Files.readString(file, StandardCharsets.UTF_8).trim();
        if (!raw.startsWith("[") || !raw.endsWith("]"))
            throw new IOException("Invalid inventory JSON");

        String body = raw.substring(1, raw.length() - 1).trim();
        List<Batch> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        Matcher m = ITEM.matcher(body);
        int end = 0;
        try {
            while (m.find()) {
                String gap = body.substring(end, m.start()).trim();
                if (!gap.equals(end == 0 ? "" : ","))
                    throw new IOException("Invalid inventory JSON separator");
                Batch b =
                        new Batch(
                                m.group(1),
                                m.group(2),
                                Integer.parseInt(m.group(3)),
                                LocalDate.parse(m.group(4)),
                                m.group(5),
                                Boolean.parseBoolean(m.group(6)));
                if (!ids.add(b.id()))
                    throw new IOException("Duplicate batch ID");
                result.add(b);
                end = m.end();
            }
            if (!body.substring(end).trim().isEmpty())
                throw new IOException("Invalid inventory JSON record");
        } catch (RuntimeException e) {
            throw new IOException("Invalid inventory data", e);
        }
        return result;
    }

    // Write JSON to a temporary file before replacing the saved file.
    // Use an atomic move when supported.
    public void save(List<Batch> batches) throws IOException {
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        StringJoiner json = new StringJoiner(",\n", "[\n", "\n]\n");
        for (Batch b : batches)
            json.add(
                    "  {\"id\":\""
                            + b.id()
                            + "\",\"product\":\""
                            + b.product()
                            + "\",\"quantity\":"
                            + b.quantity()
                            + ",\"expires\":\""
                            + b.expires()
                            + "\",\"shelf\":\""
                            + b.shelf()
                            + "\",\"estimated\":"
                            + b.estimated()
                            + "}");

        Path tmp = Files.createTempFile(target.getParent(), "inventory-", ".tmp");
        try {
            Files.writeString(tmp, json.toString(), StandardCharsets.UTF_8);
            try {
                Files.move(
                        tmp,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

}
