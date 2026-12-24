package com.localmind.departmentai.domain.dsa

/**
 * Memory-efficient Trie (Prefix Tree) for O(L) prefix search and vocabulary expansion
 * over indexed department document terms.
 */
class PrefixTrie {

    private class Node {
        val children = HashMap<Char, Node>()
        var isWord = false
    }

    private val root = Node()
    private var wordCount = 0

    fun insert(word: String) {
        val cleaned = word.lowercase().trim()
        if (cleaned.length < 2) return
        var curr = root
        for (ch in cleaned) {
            curr = curr.children.getOrPut(ch) { Node() }
        }
        if (!curr.isWord) {
            curr.isWord = true
            wordCount++
        }
    }

    fun contains(word: String): Boolean {
        val node = findNode(word.lowercase().trim())
        return node?.isWord == true
    }

    /**
     * Returns up to [limit] indexed vocabulary words sharing the given [prefix].
     */
    fun findWithPrefix(prefix: String, limit: Int = 5): List<String> {
        val cleaned = prefix.lowercase().trim()
        if (cleaned.length < 2 || limit <= 0) return emptyList()
        val start = findNode(cleaned) ?: return emptyList()
        val results = ArrayList<String>(limit)
        val buffer = StringBuilder(cleaned)
        dfs(start, buffer, limit, results)
        return results
    }

    fun size(): Int = wordCount

    fun clear() {
        root.children.clear()
        wordCount = 0
    }

    private fun findNode(str: String): Node? {
        var curr = root
        for (ch in str) {
            curr = curr.children[ch] ?: return null
        }
        return curr
    }

    private fun dfs(node: Node, buffer: StringBuilder, limit: Int, out: MutableList<String>) {
        if (out.size >= limit) return
        if (node.isWord) {
            out.add(buffer.toString())
            if (out.size >= limit) return
        }
        for ((ch, child) in node.children) {
            buffer.append(ch)
            dfs(child, buffer, limit, out)
            buffer.deleteCharAt(buffer.length - 1)
            if (out.size >= limit) return
        }
    }
}
