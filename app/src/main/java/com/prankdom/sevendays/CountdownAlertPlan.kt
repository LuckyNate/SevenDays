package com.prankdom.sevendays

import java.util.Random

internal object CountdownAlertPlan {
    private const val MINUTE = 60_000L
    const val DAY = 24 * 60 * MINUTE
    const val WEEK = 7 * DAY
    const val MIN_GAP = 45 * MINUTE
    const val MAX_DELAY = 2 * 60 * MINUTE
    private val dailyCounts = intArrayOf(3, 4, 5, 6, 8, 10, 12)

    private val messageDeck = listOf(
        // Ordinary
        "You have {time} left.",
        "Time remaining: {time}.",
        "The countdown is running.",
        "{time} to go.",
        "The seven days have begun.",
        "The timer is still running.",
        "There’s no need to watch the clock.",
        "The clock doesn’t need watching.",
        "You can leave the clock alone for now.",
        "The time will pass whether you watch it or not.",
        "There’s nothing you need to do right now.",
        "Nothing needs your attention yet.",
        "There’s still plenty of time.",
        "There’s no reason to hurry yet.",
        // Slightly off
        "You don’t need to wait here.",
        "There’s nothing to do for now.",
        "It’s too early to listen for anything.",
        "You can still make plans for later.",
        "The first few days are usually quiet.",
        "For now, it’s just a countdown.",
        "It’s normal not to notice anything at first.",
        "Most of the wait feels like any other day.",
        "You have time to get used to the quiet.",
        "There’s no need to leave a light on this early.",
        "It doesn’t matter where you are when you check.",
        "Try not to spend the whole time watching the numbers.",
        "If it feels like you’re waiting for something, that’s normal.",
        "You might find yourself listening for it before there’s anything to hear.",
        "The quiet part lasts longer than the rest.",
        "The wait is easier before you start expecting a sound.",
        "Nothing needs to announce itself yet.",
        "It’s still too far away to make out.",
        "That feeling that it’s too early won’t last.",
        "There’s room for one more night before it starts to feel close.",
        "There’s a reason the first part was quiet.",
        "The quiet doesn’t tell you how much time you have.",
        "It has had longer to wait than you have.",
        "It can be patient. It has the time.",
        // Weird
        "You have {time} left… It’s getting closer.",
        "The distance is closing. The numbers are all you get to see.",
        "Do not mistake the silence for distance.",
        "If you could hear it from here, there would be less time.",
        "It doesn’t need you to believe in it.",
        "It can wait longer than you can keep watching.",
        "There’ll be a point when it stops being far away.",
        "Whatever you expected to hear first, leave room for something quieter.",
        "It’s easier to wait when you can imagine it staying where it is.",
        "You can picture where it started. That won’t tell you where it is now.",
        "The next sound might be too ordinary to notice.",
        "There’s no guarantee you’ll hear it twice.",
        "Its patience shouldn’t be mistaken for hesitation.",
        "It has no reason to hurry. The time is already set.",
        "You can look straight at a dark window for a long time before you see past the glass.",
        "The last thing to change will be what the room sounds like.",
        "Something can cross a great distance without making a sound.",
        "Even a still room has a sound. Listen when it’s gone.",
        "The dark at the end of a passage is easy to ignore while it stays there.",
        "The little sounds are still louder than it is. For now.",
        // Off-putting
        "If you hear it pause, don’t assume it has gone.",
        "It’s close enough now that you may hear the waiting.",
        "Something is keeping still on the other side of the quiet.",
        "Whatever sound you’re waiting for, it may have learned to wait for yours.",
        "There’s a reason you can hear breathing through a wall more clearly when you hold your own.",
        "When the house settles, wait for the sound that doesn’t settle with it.",
        "The last stretch of silence may be the longest thing you remember.",
        "What comes next doesn’t need to be loud enough to wake the whole house.",
        "It doesn’t need a knock. A knock is how you ask.",
        "There will be a point when you wish it had knocked.",
        "At this distance the sound won’t have to travel down the hall.",
        "The space beneath the door will be enough for its shadow.",
        "If the light stays on, it can wait in the shadow the light makes.",
        "You can keep your eyes closed. It doesn’t need to be seen.",
        "It has been very patient about letting you feel alone.",
        "Something has to be close to hear you trying not to make a sound.",
        "The closer it gets, the less it has to do to be noticed.",
        "You can wait for another breath before you decide whose it was.",
        "It has had days to learn how a quiet house sounds.",
        "It knows how long a room can stay quiet before someone speaks.",
        "The part you’ve been waiting for can begin before you know what to call it.",
        "There may be no sound big enough to separate before from after.",
        "The last sound in the room doesn’t have to come from inside it.",
        "The dark can hold still for as long as it takes.",
        // Dream logic
        "There is a light at the bottom of the water. It’s drawing nearer to the surface.",
        "Somewhere below the floor, a congregation is waiting for someone to begin.",
        "In the last hour, every door in the house opens on the same dark water.",
        "An empty house at the bottom of the sea has left a light on for the end.",
        "Something has been counting down from the other side. Its numbers are almost gone.",
        "The dead stars will still give enough light for it to find the door.",
        "When the sea pulls back, the stairs will be there. Don’t count them.",
        "Whatever is beneath the tide has turned its face upward.",
        "In the dream the water reaches the top step. You wake to hear the next one creak.",
        "The old ones gaze upon you from the depths of insanity. Don’t let their purpose come to fruition.",
        "The sea will go quiet first. It has been keeping the sound from reaching you.",
        "There are voices beneath the water, getting ready to speak in unison.",
        "When the last number goes, the silence will have nothing left to hold it back.",
        "Whatever has been making the dark wait is about to let go.",
    )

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
            minutes >= 24 * 60 -> "${minutes / 1440}d ${minutes / 60 % 24}h"
            minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
            else -> "${minutes}m"
        }
        val count = dailyCounts.sum()
        var index = 0
        var scheduled = nextAfter(deadline, deadline - WEEK - 1)
        while (scheduled != 0L && scheduled < slot && index < count - 1) {
            index++
            scheduled = nextAfter(deadline, scheduled)
        }
        // Each scheduled alert owns a disjoint, later slice of the ordered deck.
        val first = index * messageDeck.size / count
        val limit = (index + 1) * messageDeck.size / count
        val pick = Random(deadline xor java.lang.Long.rotateLeft(slot, 17)).nextInt(limit - first)
        val line = messageDeck[first + pick]
        return if ("{time}" in line) line.replace("{time}", time) else "$time left. $line"
    }
}
