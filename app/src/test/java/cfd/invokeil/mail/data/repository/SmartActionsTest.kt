package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.data.local.EmailEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Smart pill engine: OTP copy-code, tracking, calendar, priority order. */
class SmartActionsTest {

    private fun email(
        subject: String = "",
        preview: String = "",
        body: String? = null,
        hasAttachment: Boolean = false,
        unsubscribeLink: String? = null,
    ) = EmailEntity(
        id = "e1",
        accountId = "a1",
        blobId = null,
        threadId = "t1",
        subject = subject,
        preview = preview,
        receivedAt = 0L,
        sentAt = null,
        fromName = "Sender",
        fromEmail = "x@y.z",
        toDisplay = "me",
        ccDisplay = null,
        hasAttachment = hasAttachment,
        unsubscribeLink = unsubscribeLink,
    )

    @Test fun `otp subject with code wins`() {
        val pill = SmartActions.detectOtp(email(subject = "Your verification code is 482913"))
        assertEquals("482913", pill?.code)
    }

    @Test fun `otp needs a keyword`() {
        val pill = SmartActions.detectOtp(email(subject = "482913"), bodyText = "plain digits only")
        assertNull(pill)
    }

    @Test fun `otp from body near keyword`() {
        val pill = SmartActions.detectOtp(email(subject = "GitHub"), bodyText = "Use code 190823 to confirm your sign-in.")
        assertEquals("190823", pill?.code)
    }

    @Test fun `dates are not codes`() {
        val pill = SmartActions.detectOtp(email(subject = "Invoice for 12/08"), bodyText = "Please confirm by 11/30/2026")
        assertNull(pill)
    }

    @Test fun `tracking number detected`() {
        val pill = SmartActions.detectTracking("your shipment 1Z999AA10123456784 is on the way")
        assertEquals("UPS", pill?.carrier)
        assertEquals("1Z999AA10123456784", pill?.trackingId)
    }

    @Test fun `calendar invite with date hint`() {
        val pill = SmartActions.detectCalendar("meeting invite: January 12 at 3:00 PM in the ops room")
        assertTrue(pill is SmartActions.Pill.AddToCalendar)
    }

    @Test fun `unsubscribe only with link`() {
        val pill = SmartActions.detect(email(unsubscribeLink = "https://news.example.com/u/123"))
        assertTrue(pill is SmartActions.Pill.Unsubscribe)
    }

    @Test fun `attachment pill when flag set`() {
        val pill = SmartActions.detect(email(subject = "Invoice", hasAttachment = true, unsubscribeLink = null))
        assertTrue(pill is SmartActions.Pill.ViewAttachment)
    }

    @Test fun `priority copy code beats tracking`() {
        val pill = SmartActions.detect(
            email(subject = "Your verification code is 482913"),
            bodyText = "Track your package with 1Z999AA10123456784",
        )
        assertTrue(pill is SmartActions.Pill.CopyCode)
        assertEquals("482913", (pill as SmartActions.Pill.CopyCode).code)
    }

    @Test fun `label formats`() {
        assertEquals("Copy code: 482913", SmartActions.Pill.CopyCode("482913").label)
        assertEquals("Track package", SmartActions.Pill.TrackPackage("DHL", "123").label)
    }
}
