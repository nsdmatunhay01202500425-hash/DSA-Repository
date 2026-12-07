import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Dependency-free tests. Run with java -cp build InventoryTest. */
public final class InventoryTest {
    static int checks = 0;

    static void check(boolean condition, String message) {
        checks++;
        if (!condition)
            throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Inventory.MinHeap<Integer> heap = new Inventory.MinHeap<Integer>(Comparator.naturalOrder());
        check(heap.peek() == null && heap.extractMin() == null, "empty heap");
        // Use a fixed seed and Java's PriorityQueue to check insertions and extractions reproducibly.
        Random random = new Random(217);
        PriorityQueue<Integer> expected = new PriorityQueue<>();
        for (int i = 0; i < 500; i++) {
            int v = random.nextInt(1000);
            heap.insert(v);
            expected.add(v);
            check(heap.valid() && Objects.equals(heap.peek(), expected.peek()), "insertion " + i);
        }

        for (int i = 0; i < 500; i++) {
            check(
                    Objects.equals(heap.extractMin(), expected.poll()) && heap.valid(),
                    "extraction " + i);
        }

        // Check heap construction, removal by index, repair in both directions, and a search miss.
        heap = new Inventory.MinHeap<>(Comparator.naturalOrder(), List.of(5, 3, 7, 8, 10, 12, 15));
        check(heap.valid() && heap.peek() == 3, "build heap");
        int index = heap.search(x -> x == 10);
        check(index >= 0 && heap.removeAt(index) == 10 && heap.valid(), "arbitrary removal");
        heap.replaceAt(heap.search(x -> x == 15), 1);
        check(heap.peek() == 1 && heap.valid(), "update moves up");
        heap.replaceAt(0, 99);
        check(heap.peek() == 3 && heap.valid(), "update moves down");
        check(heap.search(x -> x == 100) == -1, "search miss");

        // Use a temporary inventory to test batch validation and saved changes in isolation.
        Path folder = Files.createTempDirectory("freshtrack-test-");
        Path file = folder.resolve("inventory.json");
        try {
            Inventory inventory = new Inventory(file);
            check(inventory.nodes().size() == 30, "seed catalog");
            LocalDate date = LocalDate.now();
            Inventory.Batch b =
                    new Inventory.Batch("TEST-1", "Yogurt", 5, date.minusDays(1), "A2", false);
            inventory.add(b);
            check(inventory.peek().equals(b), "expired batch becomes root");
            check(inventory.find("TEST-1").equals(b), "find batch");
            try {
                inventory.add(b);
                throw new AssertionError("duplicate accepted");
            } catch (IllegalArgumentException e) {
                checks++;
            }
            try {
                new Inventory.Batch("TEST-2", "Yogurt", 1, date, "B1", false);
                throw new AssertionError("wrong shelf accepted");
            } catch (IllegalArgumentException e) {
                checks++;
            }
            try {
                new Inventory.Batch("TEST-2", "Yogurt", 0, date, "A1", false);
                throw new AssertionError("zero quantity accepted");
            } catch (IllegalArgumentException e) {
                checks++;
            }

            Inventory.Batch revised =
                    new Inventory.Batch("TEST-1", "Yogurt", 8, date.plusDays(90), "A1", false);
            inventory.update(b.id(), revised);
            check(
                    !inventory.peek().id().equals(b.id()) && inventory.find(b.id()).equals(revised),
                    "edit reprioritizes");
            // Reload from disk to verify that edits and removals persist, including an empty inventory.
            Inventory reload = new Inventory(file);
            check(
                    reload.find(b.id()).equals(revised) && reload.nodes().size() == 31,
                    "persist and reload");
            check(
                    reload.ordered().size() == 31 && reload.nodes().size() == 31,
                    "ordered snapshot does not remove live nodes");
            List<Inventory.Batch> ordered = reload.ordered();
            for (int i = 1; i < ordered.size(); i++)
                check(
                        Inventory.PRIORITY.compare(ordered.get(i - 1), ordered.get(i)) <= 0,
                        "ordered output");

            reload.remove(b.id());
            check(reload.find(b.id()) == null, "remove arbitrary batch");
            Inventory.Batch root = reload.peek();
            check(
                    reload.removeMin().equals(root) && reload.find(root.id()) == null,
                    "remove minimum");
            check(new Inventory(file).nodes().size() == 29, "removal persisted");
            while (reload.peek() != null)
                reload.removeMin();
            check(
                    new Inventory(file).nodes().isEmpty(),
                    "empty inventory persists without reseeding");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(folder);
        }
        System.out.println(
                "PASS: " + checks + " assertions (heap, validation, persistence, operations).");
    }
}
