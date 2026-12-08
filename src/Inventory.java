import java.time.LocalDate;
import java.nio.file.Path;
import java.io.IOException;
import java.util.*;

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

    // Earlier expiration dates come first. Batch ID breaks ties consistently.
    static final Comparator<Batch> PRIORITY =
            Comparator.comparing(Batch::expires).thenComparing(Batch::id);
    private final InventoryStore store;
    private MinHeap<Batch> heap;

    Inventory(Path file) throws IOException {
        this.store = new InventoryStore(file);
        if (store.exists())
            heap = new MinHeap<>(PRIORITY, store.load());
        else {
            heap = new MinHeap<>(PRIORITY, seed(LocalDate.now()));
            store.save(nodes());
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
            store.save(nodes());
        } catch (IOException e) {
            heap = new MinHeap<>(PRIORITY, before);
            throw e;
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
