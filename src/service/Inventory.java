package service;

import datastructure.MinHeap;
import model.Batch;
import model.Section;
import storage.InventoryStore;

import java.time.LocalDate;
import java.nio.file.Path;
import java.io.IOException;
import java.util.*;

/** Domain model and persistent inventory. Each batch is a single heap node. */
public final class Inventory {
    // Earlier expiration dates come first. Batch ID breaks ties consistently.
    public static final Comparator<Batch> PRIORITY =
            Comparator.comparing(Batch::expires).thenComparing(Batch::id);
    private final InventoryStore store;
    private MinHeap<Batch> heap;

    public Inventory(Path file) throws IOException {
        this.store = new InventoryStore(file);
        if (store.exists())
            heap = new MinHeap<>(PRIORITY, store.load());
        else {
            heap = new MinHeap<>(PRIORITY, seed(LocalDate.now()));
            store.save(nodes());
        }
    }

    public List<Batch> nodes() {
        return heap.snapshot();
    }

    public Batch peek() {
        return heap.peek();
    }

    // Date is the primary heap priority, so a batch-ID lookup must scan the array.
    int index(String id) {
        return heap.search(b -> b.id().equalsIgnoreCase(id));
    }

    public Batch find(String id) {
        int i = index(id);
        return i < 0 ? null : heap.snapshot().get(i);
    }

    public List<Batch> ordered() {
        MinHeap<Batch> copy = new MinHeap<>(PRIORITY, nodes());
        List<Batch> result = new ArrayList<>();
        while (copy.size() > 0)
            result.add(copy.extractMin());
        return result;
    }

    public void add(Batch b) throws IOException {
        if (index(b.id()) >= 0)
            throw new IllegalArgumentException("Batch ID already exists.");
        change(() -> heap.insert(b));
    }

    public void update(String id, Batch b) throws IOException {
        int i = index(id);
        if (i < 0)
            throw new IllegalArgumentException("Batch not found.");
        if (!id.equals(b.id()))
            throw new IllegalArgumentException("Batch ID cannot be changed.");
        change(() -> heap.replaceAt(i, b));
    }

    public void remove(String id) throws IOException {
        int i = index(id);
        if (i < 0)
            throw new IllegalArgumentException("Batch not found.");
        change(() -> heap.removeAt(i));
    }

    public Batch removeMin() throws IOException {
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

    public static List<Batch> seed(LocalDate today) {
        List<Batch> b = new ArrayList<>();
        int i = 0;
        for (Section s : Section.values())
            for (String p : s.products()) {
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
