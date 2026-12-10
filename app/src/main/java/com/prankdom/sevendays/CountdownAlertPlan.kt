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
        // Friendly and normal
        "Hi! Your SevenDays countdown is running.",
        "Welcome to SevenDays. We’ll check in now and then.",
        "Here’s a quick update on your countdown.",
        "Just checking in. Hope your day is going well.",
        "Your timer is right where you left it.",
        "A little heads-up from SevenDays. Have a good one.",
        "Here’s how much time is left. See you at the next check-in.",
        "Thanks for trying SevenDays. Your countdown is still going.",
        "Here’s today’s countdown update.",
        "Hope you’re having a good day. The timer is still running.",
        "A friendly reminder that your countdown is active.",
        "Nothing you need to do. Just a timer update.",
        "We’ll check in again soon. Take care.",
        "The countdown is right on schedule. Enjoy the rest of your day.",
        // Slightly off
        "Good afternoon, if it still is.",
        "Hope the rest of today goes as well as the first part.",
        "Welcome back. That’s what the reminder says either way.",
        "Here’s a quick reminder for whichever day this reaches you.",
        "There’s been no change to yesterday’s correction.",
        "Good evening. Sorry if we’re a little early with that.",
        "We moved the reminder to a quieter part of the day.",
        "Thanks for waiting. That sentence was meant to come later.",
        "This is the second copy. The first one looks exactly like it.",
        "Here’s the reminder we meant to send tomorrow.",
        "There was a line here about the weather. It doesn’t apply indoors.",
        "The greeting arrived before the rest of the message.",
        "This was marked as read before we finished writing it.",
        "We’ve put your reply back in the envelope. You don’t need to send it.",
        "The voice in the recording says hello twice. The second one sounds farther away.",
        "They moved the waiting room clock so it would be easier to hear.",
        "The receptionist says the room is free, but asks that you leave the light on.",
        "The return address on the envelope was only a floor number.",
        "Someone held the lift for us. It was going sideways.",
        "The help line picked up, but we could only hear somebody folding paper.",
        "The listing for the apartment says it gets yesterday’s light.",
        "The train board says the next service has already passed through.",
        "The man at the information desk has a name badge with a time on it.",
        "The carpet in the lobby is dry except under the umbrella stand. The umbrellas are dry.",
        // Weird
        "The lift arrived with a kitchen table inside. It went back up.",
        "The weather report paused so someone could finish chewing.",
        "The coat check handed back a wet sleeve.",
        "A houseplant was sitting in the last seat on the bus. It rang the bell.",
        "The station announced a delay, then a woman named June apologized for the taste of the water.",
        "The calendar in the lobby has a page for every room.",
        "The man in the shop window turned the sign to CLOSED from the outside.",
        "The bakery put a small unlabeled key in each bag of rolls.",
        "Every window on the block reflected a different time of day.",
        "The doorman checked the mirror for your coat, then pointed to the empty hook.",
        "The person behind the counter poured coffee for both chairs. There was only one cup.",
        "At the pool the lifeguard blew the whistle. The water got out.",
        "A woman at the bus stop called ahead to tell the bus she couldn’t make it.",
        "An overhead announcement asked everyone with a window to please close it.",
        "The museum guide pointed to the space between two paintings and lowered her voice.",
        "The driver turned the radio down so the car behind him could hear.",
        "The clock at the swimming pool is running. Its reflection is waiting.",
        "The laundromat has a washer for clothes that haven’t been worn yet.",
        "The woman in the window waves every time the train comes past, even when the train is empty.",
        "The man in the next booth reads out the prices. Something under the table reads back the names.",
        // Off-putting
        "The family in the photograph has turned their chairs toward the wall.",
        "The sound of cutlery stopped. The table was already empty.",
        "Somebody keeps saying thank you from the far end of a disconnected call.",
        "The lullaby keeps going after the singer stops to take a breath.",
        "There’s a chair in the corner with a seatbelt buckled around nothing.",
        "The guest book has the same handwriting until the page with no names.",
        "Someone is washing a spoon in the dark. It’s taking a long time.",
        "The empty clothes dryer is warm on the outside. Someone inside is counting.",
        "The answering machine played a message. The last few seconds were the sound of someone setting it down here.",
        "A hand holds the elevator door open for the empty hallway. Nobody gets on. It doesn’t move.",
        "The person on the other side of the wall has started whispering to the plaster.",
        "The empty coat moves toward the nearest chair whenever the lights dim.",
        "A woman on the radio stops in the middle of a sentence. After a while a child finishes it.",
        "The photograph changes every time it’s set facedown.",
        "A man outside the diner is smiling. In the window he is waiting for it to be his turn.",
        "The room behind the curtain is just the same room, with everybody staring at the curtain.",
        "The baby monitor picks up the sound of a room full of people trying not to laugh.",
        "Someone knocked from inside the wardrobe. All the hangers knocked back.",
        "The hallway light is still on in the picture taken after the house was knocked down.",
        "The tape goes silent. The mouth keeps moving.",
        "The little girl leaves her shoes facing the wall so they can sleep.",
        "The dentist leaves the room. In the little round mirror, the chair is still occupied.",
        "The chair across the table keeps warming up. Every time we switch chairs, it’s the same chair.",
        "The woman stacking plates keeps putting an empty space between every two.",
        // Dream logic
        "The curtains open. Another audience is sitting there, facing the other way.",
        "A woman at the breakfast table says good night. Nobody gets up.",
        "The train goes through the kitchen. The man at the table holds his coffee steady.",
        "The road runs through the living room now. At dusk the headlights sweep across the family portrait.",
        "Someone says cut. The rain stops halfway to the ground.",
        "A woman opens her handbag. An orchestra stops tuning.",
        "The voice on the radio asks for a light. One comes on behind the announcer.",
        "The man takes off his hat and inside it the weather has not changed.",
        "The lights come up on the audience. The stage stays dark. It keeps applauding.",
        "The woman folds the sound of the train and puts it under a plate.",
        "The woman at the piano takes both hands away. A second pair continues in the reflection.",
        "The milk in the glass has a front door. A light goes on upstairs.",
        "A voice behind the wallpaper says good morning. The paper peels back to a black-and-white breakfast.",
        "The curtains part on a second bedroom. There’s nobody in the bed, but the pillow turns to look.",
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
            minutes >= 24 * 60 -> "${minutes / 1440}d ${minutes / 60 % 24}h left."
            minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m left."
            else -> "${minutes}m left."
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
        return "$time ${messageDeck[first + pick]}"
    }
}
