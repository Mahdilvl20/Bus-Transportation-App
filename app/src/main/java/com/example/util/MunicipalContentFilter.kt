package com.example.util

import com.example.model.MunicipalNotificationItem

/**
 * Pure domain helper for filtering official municipal notifications while excluding points/club noise.
 */
object MunicipalContentFilter {

    private val EXCLUDED_POINTS_KEYWORDS = listOf(
        "باشگاه",
        "امتیاز",
        "bashgah",
        "reward",
        "points",
        "club",
        "score",
        "سفیران"
    )

    private val TRANSIT_KEYWORDS = listOf(
        "اتوبوس",
        "مترو",
        "تندرو",
        "brt",
        "ایستگاه",
        "حمل و نقل",
        "قطار شهری"
    )

    fun filterActiveNotifications(
        items: List<MunicipalNotificationItem>
    ): List<MunicipalNotificationItem> {
        val seenTexts = HashSet<String>()
        return items
            .asSequence()
            .filter { it.displayStatus == true }
            .mapNotNull { item ->
                val clean = item.text
                    ?.replace("\r", " ")
                    ?.replace("\n", " ")
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    .orEmpty()
                if (clean.length < 6) return@mapNotNull null
                val lower = clean.lowercase()
                if (lower == "تست" || EXCLUDED_POINTS_KEYWORDS.any { lower.contains(it) }) {
                    return@mapNotNull null
                }
                if (!seenTexts.add(clean)) return@mapNotNull null
                item.copy(text = clean)
            }
            .sortedWith(
                compareByDescending<MunicipalNotificationItem> { isTransitNotice(it.text.orEmpty()) }
                    .thenByDescending { it.id }
            )
            .toList()
    }

    fun isTransitNotice(text: String): Boolean {
        val lower = text.lowercase()
        return TRANSIT_KEYWORDS.any { lower.contains(it) }
    }
}
