package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.CustomerSubscriber
import com.example.data.model.IspPackage
import com.example.data.model.TeamWorkspace

object ExternalIntents {

    fun normalizeBdWhatsAppNumber(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.isEmpty() -> ""
            digits.startsWith("880") -> digits
            digits.startsWith("01") && digits.length == 11 -> "88$digits"
            digits.startsWith("1") && digits.length == 10 -> "880$digits"
            else -> digits
        }
    }

    fun buildWhatsAppClickLink(rawNumber: String, prefilledText: String): String {
        val normalized = normalizeBdWhatsAppNumber(rawNumber)
        if (normalized.isBlank()) return ""
        val encoded = Uri.encode(prefilledText)
        return "https://wa.me/$normalized?text=$encoded"
    }

    fun buildBillReminderMessage(
        customer: CustomerSubscriber,
        workspace: TeamWorkspace
    ): String {
        val payInfo = if (workspace.paymentNumber.isNotBlank()) {
            "পেমেন্ট নম্বর: ${workspace.paymentNumber}"
        } else {
            "পেমেন্ট করতে আমাদের নম্বরে যোগাযোগ করুন।"
        }
        return """
            আসসালামু আলাইকুম ${customer.name},
            *${workspace.businessName}* থেকে আপনার মাসিক ইন্টারনেট বিলের রিমাইন্ডার:
            • প্যাকেজ: ${customer.packageName}
            • মাসিক বিল: ${customer.monthlyFeeBdt} টাকা
            • নির্ধারিত তারিখ: প্রতি মাসের ${customer.billingDay} তারিখ
            $payInfo

            বিল পরিশোধের পর অনুগ্রহ করে মেসেজে নিশ্চিত করুন। ধন্যবাদ!
        """.trimIndent()
    }

    fun buildPackageCatalogText(
        workspace: TeamWorkspace,
        packages: List<IspPackage>
    ): String {
        val activePkgs = packages.filter { it.active }.sortedBy { it.priceBdt }
        val lines = activePkgs.joinToString("\n") {
            "🚀 ${it.name} (${it.speedMbps} Mbps) — মাত্র ${it.priceBdt} টাকা/মাস"
        }
        val waLink = buildWhatsAppClickLink(
            workspace.whatsappNumber,
            "আসসালামু আলাইকুম, আমি ${workspace.businessName}-এর নতুন ফাইবার সংযোগ নিতে চাই।"
        )
        return buildString {
            appendLine("*${workspace.businessName}* — সুপারফাস্ট ফাইবার ইন্টারনেট!")
            appendLine()
            appendLine(lines)
            appendLine("🔌 নতুন সংযোগ ফি: ${workspace.installationFee} টাকা (এককালীন)")
            if (workspace.whatsappNumber.isNotBlank()) {
                appendLine()
                appendLine("📞 সাপোর্ট ও সংযোগ: ${workspace.whatsappNumber}")
            }
            if (waLink.isNotBlank()) {
                appendLine("💬 WhatsApp লিংক: $waLink")
            }
            if (workspace.facebookPageUrl.isNotBlank()) {
                appendLine("📘 Facebook: ${workspace.facebookPageUrl}")
            }
        }.trim()
    }

    fun openWhatsAppChat(context: Context, phone: String, message: String) {
        val url = buildWhatsAppClickLink(phone, message)
        if (url.isBlank()) return
        val uri = Uri.parse(url)
        val waBusinessIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.whatsapp.w4b")
        }
        val waPersonalIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.whatsapp")
        }
        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri)
        try {
            when {
                waBusinessIntent.resolveActivity(context.packageManager) != null ->
                    context.startActivity(waBusinessIntent)
                waPersonalIntent.resolveActivity(context.packageManager) != null ->
                    context.startActivity(waPersonalIntent)
                else ->
                    context.startActivity(fallbackIntent)
            }
        } catch (_: Exception) {
            runCatching { context.startActivity(fallbackIntent) }
        }
    }

    fun openUrl(context: Context, url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        val formatted = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(formatted)))
        }
    }

    fun dialPhone(context: Context, phone: String) {
        val clean = phone.trim()
        if (clean.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
        }
    }

    fun shareText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, title))
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
