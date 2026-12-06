package com.prankdom.sevendays

import android.app.Activity

// Play builds never check GitHub or request package installation.
internal class AppUpdater(@Suppress("UNUSED_PARAMETER") activity: Activity) {
    fun resume() = Unit
    fun pause() = Unit
}
