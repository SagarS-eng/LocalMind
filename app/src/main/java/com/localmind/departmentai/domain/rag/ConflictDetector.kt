package com.localmind.departmentai.domain.rag

import com.localmind.departmentai.domain.model.ConflictPair
import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.retrieval.QueryTokenizer

/**
 * Lightweight heuristic conflict detector for retrieved passages.
 * Flags pairs of passages that share substantial topical overlap while stating different numeric
 * quantities (e.g., deadlines, days, percentages, currency) or opposing polarity terms.
 */
object ConflictDetector {

    private val NUMERIC_UNIT_PATTERN = Regex(
        "\\b(\\d+(?:\\.\\d+)?)\\s*(days?|hours?|minutes?|weeks?|months?|years?|%|percent|pm|am|usd|inr|rs\\.?|credits?)\\b",
        RegexOption.IGNORE_CASE
    )

    private val POSITIVE_MARKERS = setOf("mandatory", "required", "must", "allowed", "permitted", "approved", "eligible", "enabled")
    private val NEGATIVE_MARKERS = setOf("optional", "prohibited", "forbidden", "not allowed", "not permitted", "denied", "ineligible", "disabled", "exempt")

    fun detectConflicts(chunks: List<DocumentChunk>): List<ConflictPair> {
        if (chunks.size < 2) return emptyList()
        val conflicts = mutableListOf<ConflictPair>()

        for (i in chunks.indices) {
            for (j in i + 1 until chunks.size) {
                val a = chunks[i]
                val b = chunks[j]
                // Skip identical source location
                if (a.documentId == b.documentId && a.pageNumber == b.pageNumber && a.chunkIndex == b.chunkIndex) continue

                val tokensA = QueryTokenizer.tokenize(a.content).toSet()
                val tokensB = QueryTokenizer.tokenize(b.content).toSet()
                val overlap = tokensA.intersect(tokensB)
                val unionSize = (tokensA.size + tokensB.size - overlap.size).coerceAtLeast(1)
                val jaccard = overlap.size.toDouble() / unionSize.toDouble()

                if (overlap.size < 4 || jaccard < 0.14) continue

                // 1) Check conflicting numeric values with the same unit
                val numsA = extractNumericByUnit(a.content)
                val numsB = extractNumericByUnit(b.content)
                val conflictingUnit = numsA.keys.intersect(numsB.keys).firstOrNull { unit ->
                    numsA[unit]?.intersect(numsB[unit].orEmpty())?.isEmpty() == true &&
                        numsA[unit] != numsB[unit]
                }
                if (conflictingUnit != null) {
                    val valsA = numsA[conflictingUnit]?.joinToString(", ")
                    val valsB = numsB[conflictingUnit]?.joinToString(", ")
                    conflicts.add(
                        ConflictPair(
                            topic = overlap.take(4).joinToString(", "),
                            first = a,
                            second = b,
                            reason = "Different $conflictingUnit values: ($valsA) vs ($valsB)"
                        )
                    )
                    continue
                }

                // 2) Check opposing policy polarity
                val lowerA = a.content.lowercase()
                val lowerB = b.content.lowercase()
                val aPos = POSITIVE_MARKERS.any { lowerA.contains(it) }
                val aNeg = NEGATIVE_MARKERS.any { lowerA.contains(it) }
                val bPos = POSITIVE_MARKERS.any { lowerB.contains(it) }
                val bNeg = NEGATIVE_MARKERS.any { lowerB.contains(it) }

                if ((aPos && !aNeg && bNeg && !bPos) || (aNeg && !aPos && bPos && !bNeg)) {
                    conflicts.add(
                        ConflictPair(
                            topic = overlap.take(4).joinToString(", "),
                            first = a,
                            second = b,
                            reason = "Potentially conflicting requirement or permission wording"
                        )
                    )
                }
            }
        }

        return conflicts.take(3)
    }

    private fun extractNumericByUnit(text: String): Map<String, Set<String>> {
        val map = mutableMapOf<String, MutableSet<String>>()
        NUMERIC_UNIT_PATTERN.findAll(text).forEach { match ->
            val value = match.groupValues[1]
            val unit = normalizeUnit(match.groupValues[2].lowercase())
            map.getOrPut(unit) { mutableSetOf() }.add(value)
        }
        return map
    }

    private fun normalizeUnit(raw: String): String = when {
        raw.startsWith("day") -> "days"
        raw.startsWith("hour") -> "hours"
        raw.startsWith("minute") -> "minutes"
        raw.startsWith("week") -> "weeks"
        raw.startsWith("month") -> "months"
        raw.startsWith("year") -> "years"
        raw == "%" || raw == "percent" -> "percent"
        raw.startsWith("credit") -> "credits"
        raw == "rs" || raw == "rs." || raw == "inr" -> "inr"
        else -> raw
    }
}
