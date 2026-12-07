import java.time.LocalDate;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;

/** Domain model and persistent inventory. Each batch is a single heap node. */
final class Inventory {
    enum Section {
        A(
                "Dairy",
                "Refrigerated",
                "milk.svg",
                "#e8f2fb",
                "Fresh Milk 1L",
                "Yogurt",
                "Cheese",
                "Cream",
                "Butter"),
        B(
                "Meat & Poultry",
                "Refrigerated",
                "beef.svg",
                "#fcebea",
                "Pork",
                "Beef",
                "Chicken",
                "Ground Pork",
                "Ground Beef"),
        C("Seafood", "Chilled", "fish.svg", "#e5f5fa", "Tilapia", "Tuna", "Shrimp", "Squid", "Milkfish"),
        D(
                "Fruits",
                "Produce",
                "apple.svg",
                "#fff2d9",
                "Banana",
                "Mango",
                "Papaya",
                "Watermelon",
                "Pineapple"),
        E(
                "Vegetables",
                "Produce",
                "carrot.svg",
                "#e9f4e6",
                "Lettuce",
                "Cabbage",
                "Carrots",
                "Tomatoes",
                "Cucumber"),
        F(
                "Bakery",
                "Bakery",
                "croissant.svg",
                "#f6ecdf",
                "Sliced Bread",
                "Pandesal",
                "Croissants",
                "Muffins",
                "Fresh Buns");
        final String label, storage, iconFile, color;
        final List<String> products;

        Section(String label, String storage, String iconFile, String color, String... products) {
            this.label = label;
            this.storage = storage;
            this.iconFile = iconFile;
            this.color = color;
            this.products = List.of(products);
        }

        static Section of(String product) {
            for (Section s : values())
                if (s.products.contains(product))
                    return s;
            throw new IllegalArgumentException("Choose a product from the catalog.");
        }
    }

    record Batch(
            String id,
            String product,
            int quantity,
            LocalDate expires,
            String shelf,
            boolean estimated) {
        Batch {
            Objects.requireNonNull(id);
            Objects.requireNonNull(expires);
            Section s = Section.of(product);
            if (!id.matches("[A-Z0-9-]{1,30}"))
                throw new IllegalArgumentException(
                        "Batch ID must contain 1–30 letters, digits or hyphens.");
            if (quantity < 1 || quantity > 1000000)
                throw new IllegalArgumentException("Quantity must be 1–1,000,000.");
            if (!shelf.matches(s.name() + "[1-3]"))
                throw new IllegalArgumentException("Select a shelf in the product's section.");
        }

        Section section() {
            return Section.of(product);
        }
    }

    /** A reusable binary min-heap, implemented directly rather than using PriorityQueue. */
    static final class MinHeap<T> {
        private final ArrayList<T> nodes = new ArrayList<>();
        private final Comparator<T> order;

        MinHeap(Comparator<T> order) {
            this.order = order;
        }

        MinHeap(Comparator<T> order, Collection<T> items) {
            this(order);
            nodes.addAll(items);
            for (int i = nodes.size() / 2 - 1; i >= 0; i--)
                down(i);
        }

        int size() {
            return nodes.size();
        }

        List<T> snapshot() {
            return List.copyOf(nodes);
        }

        T peek() {
            return nodes.isEmpty() ? null : nodes.get(0);
        }

        int search(java.util.function.Predicate<T> predicate) {
            for (int i = 0; i < nodes.size(); i++)
                if (predicate.test(nodes.get(i)))
                    return i;
            return -1;
        }

        // Append at the next open leaf, then sift up past parents with later priority.
        void insert(T item) {
            nodes.add(Objects.requireNonNull(item));
            up(nodes.size() - 1);
        }

        T extractMin() {
            return nodes.isEmpty() ? null : removeAt(0);
        }

        // If removal leaves a gap, fill it with the last node and sift it up or down.
        T removeAt(int index) {
            T removed = nodes.get(index);
            T last = nodes.remove(nodes.size() - 1);
            if (index < nodes.size()) {
                nodes.set(index, last);
                repair(index);
            }
            return removed;
        }

        void replaceAt(int index, T item) {
            nodes.set(index, Objects.requireNonNull(item));
            repair(index);
        }

        private void repair(int i) {
            if (i > 0 && less(i, (i - 1) / 2))
                up(i);
            else
                down(i);
        }

        private boolean less(int a, int b) {
            return order.compare(nodes.get(a), nodes.get(b)) < 0;
        }

        private void swap(int a, int b) {
            Collections.swap(nodes, a, b);
        }

        private void up(int i) {
            while (i > 0) {
                int p = (i - 1) / 2;
                if (!less(i, p))
                    break;
                swap(i, p);
                i = p;
            }
        }

        private void down(int i) {
            while (i < nodes.size()) {
                int l = 2 * i + 1, r = l + 1, m = i;
                if (l < nodes.size() && less(l, m))
                    m = l;
                if (r < nodes.size() && less(r, m))
                    m = r;
                if (m == i)
                    break;
                swap(i, m);
                i = m;
            }
        }

        boolean valid() {
            for (int i = 1; i < nodes.size(); i++)
                if (less(i, (i - 1) / 2))
                    return false;
            return true;
        }
    }

    // Earlier expiration dates come first. Batch ID breaks ties consistently.
    static final Comparator<Batch> PRIORITY =
            Comparator.comparing(Batch::expires).thenComparing(Batch::id);
    private final Path file;
    private MinHeap<Batch> heap;

    Inventory(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file))
            heap = new MinHeap<>(PRIORITY, load());
        else {
            heap = new MinHeap<>(PRIORITY, seed(LocalDate.now()));
            save();
        }
    }

    List<Batch> nodes() {
        return heap.snapshot();
    }

    Batch peek() {
        return heap.peek();
    }

    // Date is the primary heap priority, so a batch-ID lookup must scan the array.
    int index(String id) {
        return heap.search(b -> b.id.equalsIgnoreCase(id));
    }

    Batch find(String id) {
        int i = index(id);
        return i < 0 ? null : heap.snapshot().get(i);
    }

    List<Batch> ordered() {
        MinHeap<Batch> copy = new MinHeap<>(PRIORITY, nodes());
        List<Batch> result = new ArrayList<>();
        while (copy.size() > 0)
            result.add(copy.extractMin());
        return result;
    }

    void add(Batch b) throws IOException {
        if (index(b.id) >= 0)
            throw new IllegalArgumentException("Batch ID already exists.");
        change(() -> heap.insert(b));
    }

    void update(String id, Batch b) throws IOException {
        int i = index(id);
        if (i < 0)
            throw new IllegalArgumentException("Batch not found.");
        if (!id.equals(b.id))
            throw new IllegalArgumentException("Batch ID cannot be changed.");
        change(() -> heap.replaceAt(i, b));
    }

    void remove(String id) throws IOException {
        int i = index(id);
        if (i < 0)
            throw new IllegalArgumentException("Batch not found.");
        change(() -> heap.removeAt(i));
    }

    Batch removeMin() throws IOException {
        Batch b = heap.peek();
        if (b == null)
            throw new IllegalArgumentException("Inventory is empty.");
        change(() -> heap.extractMin());
        return b;
    }

    // Keep a snapshot so a failed save can roll back the in-memory update.
    private void change(Runnable action) throws IOException {
        List<Batch> before = nodes();
        action.run();
        try {
            save();
        } catch (IOException e) {
            heap = new MinHeap<>(PRIORITY, before);
            throw e;
        }
    }

    private static final Pattern ITEM =
            Pattern.compile(
                    "\\{\\s*\"id\":\s*\"([A-Z0-9-]+)\",\\s*\"product\":\s*\"([^\"]+)\",\\s*\"quantity\":\s*(\\d+),\\s*\"expires\":\s*\"([0-9-]+)\",\\s*\"shelf\":\s*\"([A-F][1-3])\",\\s*\"estimated\":\s*(true|false)\\s*\\}");

    private List<Batch> load() throws IOException {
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
                if (!ids.add(b.id))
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
    private void save() throws IOException {
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        StringJoiner json = new StringJoiner(",\n", "[\n", "\n]\n");
        for (Batch b : nodes())
            json.add(
                    "  {\"id\":\""
                            + b.id
                            + "\",\"product\":\""
                            + b.product
                            + "\",\"quantity\":"
                            + b.quantity
                            + ",\"expires\":\""
                            + b.expires
                            + "\",\"shelf\":\""
                            + b.shelf
                            + "\",\"estimated\":"
                            + b.estimated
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

    static List<Batch> seed(LocalDate today) {
        List<Batch> b = new ArrayList<>();
        int i = 0;
        for (Section s : Section.values())
            for (String p : s.products) {
                int days = i == 0 ? 1 : i == 25 ? 2 : 3 + (i * 7) % 18;
                b.add(
                        new Batch(
                                String.format("%s-%03d", s.name(), i + 1),
                                p,
                                12 + (i * 11) % 39,
                                today.plusDays(days),
                                s.name() + (i % 3 + 1),
                                s == Section.D || s == Section.E));
                i++;
            }
        return b;
    }
}
