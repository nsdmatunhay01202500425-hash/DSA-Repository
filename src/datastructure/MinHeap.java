package datastructure;


import java.util.*;

/** A reusable binary min-heap, implemented directly rather than using PriorityQueue. */
public final class MinHeap<T> {
    private final ArrayList<T> nodes = new ArrayList<>();
    private final Comparator<T> order;

    public MinHeap(Comparator<T> order) {
        this.order = order;
    }

    public MinHeap(Comparator<T> order, Collection<T> items) {
        this(order);
        nodes.addAll(items);
        for (int i = nodes.size() / 2 - 1; i >= 0; i--)
            down(i);
    }

    public int size() {
        return nodes.size();
    }

    public List<T> snapshot() {
        return List.copyOf(nodes);
    }

    public T peek() {
        return nodes.isEmpty() ? null : nodes.get(0);
    }

    public int search(java.util.function.Predicate<T> predicate) {
        for (int i = 0; i < nodes.size(); i++)
            if (predicate.test(nodes.get(i)))
                return i;
        return -1;
    }

    // Append at the next open leaf, then sift up past parents with later priority.
    public void insert(T item) {
        nodes.add(Objects.requireNonNull(item));
        up(nodes.size() - 1);
    }

    public T extractMin() {
        return nodes.isEmpty() ? null : removeAt(0);
    }

    // If removal leaves a gap, fill it with the last node and sift it up or down.
    public T removeAt(int index) {
        T removed = nodes.get(index);
        T last = nodes.remove(nodes.size() - 1);
        if (index < nodes.size()) {
            nodes.set(index, last);
            repair(index);
        }
        return removed;
    }

    public void replaceAt(int index, T item) {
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

    public boolean valid() {
        for (int i = 1; i < nodes.size(); i++)
            if (less(i, (i - 1) / 2))
                return false;
        return true;
    }
}
