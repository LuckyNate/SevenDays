package com.prankdom.sevendays

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.text.InputType
import android.widget.EditText

@Suppress("DEPRECATION")
internal class SelfTextTest(private val activity: Activity) {
    companion object {
        const val available = true
        private const val PICK_NUMBER = 4701
        private const val MESSAGE =
            "SevenDays test gift (no payment or activation): https://github.com/LuckyNate/SevenDays/releases/latest/download/SevenDays.apk"
    }

    fun open() {
        if (activity.isFinishing || activity.isDestroyed) return
        val number = EditText(activity).apply {
            hint = "Your phone number"
            inputType = InputType.TYPE_CLASS_PHONE
            isSingleLine = true
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Send Test Gift")
            .setMessage("Pick your own contact or enter your number. Nothing is sent until you tap Send in Messages.")
            .setView(number)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Pick contact", null)
            .setPositiveButton("Open Messages", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            try {
                activity.startActivityForResult(
                    Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE), PICK_NUMBER
                )
                dialog.dismiss()
            } catch (_: ActivityNotFoundException) {
                number.error = "Contacts picker unavailable. Enter your number."
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val addressedTo = clean(number.text.toString())
            if (addressedTo == null) {
                number.error = "Enter a valid phone number."
            } else if (compose(addressedTo)) {
                dialog.dismiss()
            } else {
                number.error = "No texting app is available."
            }
        }
    }

    fun handleResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != PICK_NUMBER) return false
        if (resultCode != Activity.RESULT_OK) return true
        val uri = data?.data
        val number = try {
            if (uri?.scheme != "content") null else
                activity.contentResolver.query(uri, arrayOf(Phone.NUMBER), null, null, null)?.use { row ->
                    if (row.moveToFirst()) row.getString(0)?.let(::clean) else null
                }
        } catch (_: RuntimeException) {
            null
        }
        if (number == null || !compose(number)) open()
        return true
    }

    private fun clean(value: String): String? {
        val number = value.trim().replace(Regex("[\\s().-]"), "")
        return number.takeIf { Regex("\\+?[0-9]{7,15}").matches(it) }
    }

    private fun compose(number: String): Boolean {
        return try {
            activity.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                .putExtra("sms_body", MESSAGE))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
