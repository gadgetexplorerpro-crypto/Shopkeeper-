package com.example.domain.contact

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.domain.accounting.MoneyUtils

object ContactActions {

    /**
     * Formats a raw phone input for tel: URI dialing (keeps leading '+' and digits).
     */
    fun normalizeForDial(rawPhone: String): String {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder()
        trimmed.forEachIndexed { idx, ch ->
            if (ch.isDigit() || (ch == '+' && idx == 0)) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Normalizes a phone number into E.164 digits without '+' for https://wa.me/<digits>.
     * Handles Pakistani local formats like 0300-1234567 -> 923001234567,
     * 00923001234567 -> 923001234567, +92 300 1234567 -> 923001234567,
     * and 3001234567 (10 digits starting with 3) -> 923001234567.
     */
    fun normalizeForWhatsApp(rawPhone: String, defaultCountryCode: String = "92"): String {
        val digitsOnly = rawPhone.filter(Char::isDigit)
        if (digitsOnly.isEmpty()) return ""
        return when {
            rawPhone.trim().startsWith("+") -> digitsOnly
            digitsOnly.startsWith("00") && digitsOnly.length > 4 -> digitsOnly.drop(2)
            digitsOnly.startsWith("0") && digitsOnly.length in 10..12 -> defaultCountryCode + digitsOnly.drop(1)
            digitsOnly.length == 10 && digitsOnly.startsWith("3") -> defaultCountryCode + digitsOnly
            else -> digitsOnly
        }
    }

    fun buildWhatsAppUri(rawPhone: String, message: String? = null): Uri? {
        val waNumber = normalizeForWhatsApp(rawPhone)
        if (waNumber.length < 7) return null
        val base = "https://wa.me/$waNumber"
        val url = if (!message.isNullOrBlank()) {
            "$base?text=${Uri.encode(message)}"
        } else {
            base
        }
        return Uri.parse(url)
    }

    fun buildKhataMessage(
        businessName: String,
        partyName: String,
        balanceMinor: Long,
        currencyCode: String,
        isCustomer: Boolean
    ): String {
        val shop = businessName.ifBlank { "our shop" }
        return if (isCustomer) {
            if (balanceMinor > 0L) {
                "Assalam-o-Alaikum $partyName, your current Khata balance at $shop is ${MoneyUtils.formatMinor(balanceMinor, currencyCode)}."
            } else {
                "Assalam-o-Alaikum $partyName, greetings from $shop."
            }
        } else {
            if (balanceMinor > 0L) {
                "Assalam-o-Alaikum $partyName, regarding our supplier account balance of ${MoneyUtils.formatMinor(balanceMinor, currencyCode)} with $shop."
            } else {
                "Assalam-o-Alaikum $partyName, greetings from $shop."
            }
        }
    }

    fun dialPhone(context: Context, rawPhone: String): Boolean {
        val normalized = normalizeForDial(rawPhone)
        if (normalized.isBlank()) return false
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$normalized")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openWhatsApp(context: Context, rawPhone: String, message: String? = null): Boolean {
        val uri = buildWhatsAppUri(rawPhone, message) ?: return false
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
