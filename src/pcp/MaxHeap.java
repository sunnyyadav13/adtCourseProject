package pcp;

import java.util.Arrays;

/**
 * Indexed binary max-heap (max-priority queue) on the items 0..capacity-1,
 * following CLRS 6.5. An index array {@code where[item]} gives the position of
 * an item in the heap, so INCREASE-KEY finds it in O(1); INSERT, EXTRACT-MAX
 * and INCREASE-KEY take O(log n).
 *
 * <p>Order: larger key first; among equal keys the smaller item first (this is
 * the key pair (d, -v) used by Dijkstra-MAX, giving deterministic ties).
 */
public final class MaxHeap {
    private final int[] heap;
    private final int[] where;          // -1 when not in the heap
    private final int[] key;
    private int size = 0;

    public MaxHeap(int capacity) {
        heap = new int[capacity];
        where = new int[capacity];
        key = new int[capacity];
        Arrays.fill(where, -1);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public boolean contains(int item) {
        return where[item] >= 0;
    }

    public int key(int item) {
        return key[item];
    }

    /** true if item a must be above item b. */
    private boolean above(int a, int b) {
        return key[a] > key[b] || (key[a] == key[b] && a < b);
    }

    private void swap(int i, int j) {
        int t = heap[i];
        heap[i] = heap[j];
        heap[j] = t;
        where[heap[i]] = i;
        where[heap[j]] = j;
    }

    private void siftUp(int i) {
        while (i > 0) {
            int p = (i - 1) / 2;
            if (!above(heap[i], heap[p])) {
                break;
            }
            swap(i, p);
            i = p;
        }
    }

    private void maxHeapify(int i) {                       // CLRS MAX-HEAPIFY
        while (true) {
            int l = 2 * i + 1, r = 2 * i + 2, largest = i;
            if (l < size && above(heap[l], heap[largest])) {
                largest = l;
            }
            if (r < size && above(heap[r], heap[largest])) {
                largest = r;
            }
            if (largest == i) {
                return;
            }
            swap(i, largest);
            i = largest;
        }
    }

    /** MAX-HEAP-INSERT. */
    public void insert(int item, int k) {
        if (where[item] >= 0) {
            throw new IllegalArgumentException("item " + item + " already in heap");
        }
        heap[size] = item;
        where[item] = size;
        key[item] = k;
        size++;
        siftUp(size - 1);
    }

    public int peekMax() {
        if (size == 0) {
            throw new IllegalStateException("heap underflow");
        }
        return heap[0];
    }

    /** HEAP-EXTRACT-MAX: removes and returns the item with the largest key. */
    public int extractMax() {
        if (size == 0) {
            throw new IllegalStateException("heap underflow");
        }
        int top = heap[0];
        size--;
        where[top] = -1;
        if (size > 0) {
            heap[0] = heap[size];
            where[heap[0]] = 0;
            maxHeapify(0);
        }
        return top;
    }

    /** HEAP-INCREASE-KEY. */
    public void increaseKey(int item, int k) {
        if (where[item] < 0) {
            throw new IllegalArgumentException("item " + item + " not in heap");
        }
        if (k < key[item]) {
            throw new IllegalArgumentException("new key is smaller than current key");
        }
        key[item] = k;
        siftUp(where[item]);
    }
}
