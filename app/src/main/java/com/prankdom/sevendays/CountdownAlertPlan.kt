package com.prankdom.sevendays

import java.util.Random

internal object CountdownAlertPlan {
    private const val MINUTE = 60_000L
    const val DAY = 24 * 60 * MINUTE
    const val WEEK = 7 * DAY
    const val MIN_GAP = 45 * MINUTE
    const val MAX_DELAY = 2 * 60 * MINUTE
    private val dailyCounts = intArrayOf(3, 4, 5, 6, 8, 10, 12)

    fun nextAfter(deadline: Long, after: Long): Long {
        if (after >= deadline) return 0
        val start = deadline - WEEK
        val random = Random(deadline)
        dailyCounts.forEachIndexed { day, count ->
            val slotLength = DAY / count
            for (slot in 0 until count) {
                // Vary the position inside each slot without letting adjacent alerts bunch up.
                val fraction = 25 + random.nextInt(51)
                val time = start + day * DAY + slot * slotLength + slotLength * fraction / 100
                if (time > after) return time
            }
        }
        return 0
    }

    fun message(deadline: Long, now: Long, slot: Long): String {
        val remaining = (deadline - now).coerceIn(1, WEEK)
        val minutes = (remaining + MINUTE - 1) / MINUTE
        val time = when {
            minutes >= 24 * 60 -> "${minutes / 1440}d ${minutes / 60 % 24}h left."
            minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m left."
            else -> "${minutes}m left."
        }
        val variants = when {
            remaining > 5 * DAY -> listOf(
                "Your SevenDays countdown is running.",
                "This is your SevenDays countdown reminder.",
                "Your countdown ends in less than a week."
            )
            remaining > 2 * DAY -> listOf(
                "We filed this reminder under Miscellaneous.",
                "No response is required. We’ve marked you present.",
                "This is the corrected reminder. There was no original.",
                "Please disregard the attachment. There is no attachment.",
                "The lost-and-found has nothing to report. Please check again."
            )
            remaining > DAY -> listOf(
                "Reminder 4 was filed under a different number. Check the countdown.",
                "We’ve moved the meeting to yesterday. The deadline is unchanged.",
                "Check the countdown. The instructions arrived in the wrong order.",
                "The replacement form is blank on both sides. Please hurry."
            )
            remaining > 4 * 60 * MINUTE -> listOf(
                "The deadline is today. Page two is dated tomorrow.",
                "Open SevenDays now. The envelope was empty when we sealed it.",
                "Check the countdown. The person taking minutes has written down only your arrival.",
                "The office closes at zero. We can’t find the door.",
                "No extension was requested. One was denied anyway."
            )
            else -> listOf(
                "Open SevenDays. There isn’t time to print the rest.",
                "Check the countdown now. The schedule goes straight from now to after.",
                "Last call. We’ve crossed out the part that comes next."
            )
        }
        return "$time ${variants[Random(slot).nextInt(variants.size)]} Open the app for the gift option."
    }
}
