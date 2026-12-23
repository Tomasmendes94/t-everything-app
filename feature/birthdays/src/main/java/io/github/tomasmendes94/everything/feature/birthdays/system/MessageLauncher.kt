package io.github.tomasmendes94.everything.feature.birthdays.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.tomasmendes94.everything.feature.birthdays.domain.MessageLinks

/**
 * Hands a message over to WhatsApp or the SMS app. Nothing is ever sent automatically: the other
 * app opens with the text filled in and the user presses Send there.
 */
object MessageLauncher {
    private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b") // regular, Business

    /** Package name of the installed WhatsApp, or null. Visible thanks to <queries> in the manifest. */
    fun whatsAppPackage(context: Context): String? =
        WHATSAPP_PACKAGES.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    /**
     * Opens the chat with [number] (normalized, digits only) and [text] pre-filled. Without a number
     * WhatsApp opens its "send to…" picker with the text. Returns false if WhatsApp couldn't be opened.
     */
    fun openWhatsApp(context: Context, number: String?, text: String): Boolean {
        val pkg = whatsAppPackage(context) ?: return false
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg)
        if (number == null) return start(context, share)
        val chat = Intent(Intent.ACTION_VIEW, Uri.parse(MessageLinks.whatsAppUrl(number, text))).setPackage(pkg)
        return start(context, chat) || start(context, share)
    }

    /** Opens the default SMS app with [text]; with no number the user picks the recipient there. */
    fun openSms(context: Context, number: String?, text: String): Boolean {
        val uri = Uri.parse("smsto:" + (number?.let { "+$it" } ?: ""))
        return start(context, Intent(Intent.ACTION_SENDTO, uri).putExtra("sms_body", text))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
