package com.localmind.departmentai.domain.retrieval

object QueryTokenizer {

    private val STOP_WORDS = setOf(
        "a", "an", "and", "are", "as", "at", "be", "by", "can", "could", "did", "do", "does",
        "for", "from", "had", "has", "have", "how", "i", "if", "in", "is", "it", "its", "me",
        "my", "of", "on", "or", "our", "should", "tell", "that", "the", "their", "them", "there",
        "these", "this", "those", "to", "us", "was", "we", "were", "what", "when", "where",
        "which", "who", "whom", "why", "will", "with", "would", "you", "your", "about", "into",
        "please", "give", "show", "list", "explain", "according"
    )

    /**
     * Lightweight, zero-RAM offline synonym table for common academic & department terms.
     * Boosts lexical recall without requiring an extra embedding model download.
     */
    private val SYNONYM_GROUPS: List<Set<String>> = listOf(
        setOf("leave", "absence", "vacation", "holiday", "timeoff"),
        setOf("exam", "examination", "test", "assessment", "quiz"),
        setOf("attendance", "present", "absent", "absenteeism"),
        setOf("fee", "fees", "tuition", "payment", "cost", "charge"),
        setOf("deadline", "due", "submission", "cutoff"),
        setOf("rule", "policy", "regulation", "guideline", "procedure"),
        setOf("salary", "pay", "compensation", "stipend", "wage"),
        setOf("mark", "marks", "grade", "grades", "score", "cgpa", "gpa"),
        setOf("schedule", "timetable", "timing", "hours", "calendar"),
        setOf("lab", "laboratory", "practical"),
        setOf("student", "learner", "candidate", "pupil"),
        setOf("faculty", "teacher", "professor", "instructor", "staff"),
        setOf("project", "thesis", "dissertation", "assignment"),
        setOf("scholarship", "grant", "fellowship", "aid")
    )

    private val SYNONYM_INDEX: Map<String, Set<String>> = buildMap {
        for (group in SYNONYM_GROUPS) {
            for (term in group) {
                put(term, group - term)
            }
        }
    }

    fun tokenize(text: String): List<String> {
        return text.lowercase()
            .replace(Regex("[^a-z0-9\\s_-]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim('-', '_') }
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
    }

    /**
     * Expands tokens with lightweight offline synonyms for better recall.
     */
    fun expandWithSynonyms(tokens: List<String>, maxPerToken: Int = 2): List<String> {
        val result = LinkedHashSet<String>()
        for (t in tokens) {
            result.add(t)
            val syns = SYNONYM_INDEX[t] ?: continue
            syns.take(maxPerToken).forEach { result.add(it) }
        }
        return result.toList()
    }

    /**
     * Builds a safe FTS5/FTS4 OR query string using sanitized alphanumeric tokens.
     */
    fun toFtsQuery(tokens: List<String>): String {
        return expandWithSynonyms(tokens)
            .map { it.replace(Regex("[^a-z0-9]"), "") }
            .filter { it.length >= 2 }
            .distinct()
            .joinToString(" OR ") { "\"$it\"*" }
    }
}
