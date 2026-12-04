package com.example

import com.example.domain.contact.ContactActions
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContactActionsTest {

    @Test
    fun normalizeForDial_preservesLeadingPlusAndStripsFormatting() {
        assertEquals("+923001234567", ContactActions.normalizeForDial("+92 300-123 4567"))
        assertEquals("03001234567", ContactActions.normalizeForDial("0300-1234567"))
        assertEquals("", ContactActions.normalizeForDial("   "))
    }

    @Test
    fun normalizeForWhatsApp_convertsPakistaniAndInternationalNumbers() {
        assertEquals("923001234567", ContactActions.normalizeForWhatsApp("0300-1234567"))
        assertEquals("923001234567", ContactActions.normalizeForWhatsApp("+92 300 1234567"))
        assertEquals("923001234567", ContactActions.normalizeForWhatsApp("00923001234567"))
        assertEquals("923001234567", ContactActions.normalizeForWhatsApp("3001234567"))
        assertEquals("447700900123", ContactActions.normalizeForWhatsApp("+44 7700 900123"))
    }

    @Test
    fun buildWhatsAppUri_andKhataMessage_includeEncodedReminderWhenBalancePositive() {
        val msg = ContactActions.buildKhataMessage(
            businessName = "Madina Store",
            partyName = "Ali",
            balanceMinor = 250000L,
            currencyCode = "PKR",
            isCustomer = true
        )
        assertTrue(msg.contains("PKR 2,500"))
        assertTrue(msg.contains("Madina Store"))

        val uri = ContactActions.buildWhatsAppUri("03001234567", msg)
        assertNotNull(uri)
        assertEquals("wa.me", uri!!.host)
        assertEquals("/923001234567", uri.path)
        assertTrue(uri.getQueryParameter("text")!!.contains("PKR 2,500"))
    }
}
