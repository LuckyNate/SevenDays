package com.prankdom.sevendays

import android.app.Activity
import android.content.Intent

@Suppress("UNUSED_PARAMETER")
internal class SelfTextTest(activity: Activity) {
    companion object { const val available = false }

    fun open() = Unit

    fun handleResult(requestCode: Int, resultCode: Int, data: Intent?) = false
}
