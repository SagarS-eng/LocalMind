package com.localmind.departmentai.domain.dsa

import java.util.PriorityQueue

/**
 * O(N log K) bounded Min-Heap selector that keeps only the K highest-scoring items.
 * Much more memory- and CPU-efficient than sorting the full candidate list when K << N.
 */
object TopKHeap {

    fun <T> selectTopK(
        items: Iterable<T>,
        k: Int,
        scoreSelector: (T) -> Double
    ): List<T> {
        if (k <= 0) return emptyList()
        val heap = PriorityQueue<Pair<T, Double>>(k + 1) { a, b ->
            a.second.compareTo(b.second)
        }
        for (item in items) {
            val score = scoreSelector(item)
            if (heap.size < k) {
                heap.offer(item to score)
            } else {
                val weakest = heap.peek()
                if (weakest != null && score > weakest.second) {
                    heap.poll()
                    heap.offer(item to score)
                }
            }
        }
        val result = ArrayList<T>(heap.size)
        while (heap.isNotEmpty()) {
            result.add(heap.poll()!!.first)
        }
        result.reverse()
        return result
    }
}
