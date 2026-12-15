package cfd.invokeil.mail.ui.navigation

import android.net.Uri
import cfd.invokeil.mail.data.repository.AccountRepository

/** String-based routes for all 37 screens. */
object Routes {
    const val WELCOME = "welcome"
    const val SERVER_SETUP = "serverSetup"
    const val SIGN_IN = "signIn"
    const val TWO_FACTOR = "twoFactor"
    const val FIRST_SYNC = "firstSync"
    const val INBOX = "inbox"
    const val MESSAGE_DETAIL = "messageDetail/{emailId}"
    const val COMPOSE = "compose"
    const val COMPOSE_REPLY = "compose/{emailId}?mode={mode}"
    const val SEARCH = "search"
    const val DRAFTS_OUTBOX = "draftsOutbox"
    const val ATTACHMENT_VIEWER = "attachment/{emailId}/{attachmentName}"
    const val SETTINGS = "settings"
    const val IDENTITIES = "identities"
    const val SYNC_STORAGE = "syncStorage"
    const val PRIVACY = "privacy"
    const val DEVICES = "devices"
    const val RE_AUTH = "reAuth"
    const val ZERO_ACCESS = "zeroAccess"
    const val NOTIFICATIONS = "notifications"
    const val APPEARANCE = "appearance"
    const val ABOUT = "about"
    const val CALENDAR = "calendar"
    const val EVENT_DETAIL = "eventDetail/{eventId}"
    const val CONTACTS = "contacts"
    const val CONTACT_DETAIL = "contactDetail/{contactId}"
    const val DRIVE = "drive"
    const val DRIVE_FILE = "driveFile/{fileId}"
    const val BOOKING = "booking"
    const val ADMIN = "admin"
    const val AI = "ai"

    // Path segments are URI-encoded: server-controlled attachment names and
    // CalDAV/CardDAV UIDs can contain '/' '?' '#' which would otherwise break
    // route matching (IllegalArgumentException at navigate).
    private fun enc(segment: String): String = Uri.encode(segment)

    fun messageDetail(emailId: String) = "messageDetail/${enc(emailId)}"
    fun composeReply(emailId: String, mode: String) = "compose/${enc(emailId)}?mode=$mode"
    fun attachment(emailId: String, name: String) = "attachment/${enc(emailId)}/${enc(name)}"
    fun eventDetail(eventId: String) = "eventDetail/${enc(eventId)}"
    fun contactDetail(id: String) = "contactDetail/${enc(id)}"
    fun driveFile(id: String) = "driveFile/${enc(id)}"

    /** Start destination per splash routing. */
    fun forStart(dest: AccountRepository.StartDest): String = when (dest) {
        AccountRepository.StartDest.NeedsOnboarding -> WELCOME
        AccountRepository.StartDest.NeedsReauth -> RE_AUTH
        AccountRepository.StartDest.HasAccount -> INBOX
    }
}
