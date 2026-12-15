package cfd.invokeil.mail

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.core.datastore.AppearanceSettings
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.core.security.AppLockManager
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.domain.NotificationAction
import cfd.invokeil.mail.notification.Notifier
import cfd.invokeil.mail.ui.components.DaklySplashOverlay
import cfd.invokeil.mail.ui.navigation.DaklyNavHost
import cfd.invokeil.mail.ui.theme.DaklyTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var appearanceRepository: AppearanceRepository
    @Inject lateinit var generalSettingsRepository: GeneralSettingsRepository
    @Inject lateinit var accountRepository: AccountRepository
    @Inject lateinit var appLockManager: AppLockManager
    @Inject lateinit var emailRepository: EmailRepository

    private var pendingNotificationAction: String? = null
    private var pendingEmailId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Owner rule: the splash shows ONLY dakly-loader.svg, centered, on the
        // loader's own black canvas. No wordmark, no "by Mailflare", nothing else.
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        consumeIntent(intent)

        // Routing decided from local state only (cold start: no network on the path).
        val startDest = runBlocking { accountRepository.startDestination() }
        val initialAppearance = appearanceRepository.snapshotBlocking()
        val appLockEnabled = runBlocking { generalSettingsRepository.settings.first().appLockEnabled }
        val lockGate = mutableStateOf(appLockEnabled)

        setContent {
            val appearance by appearanceRepository.settings.collectAsStateWithLifecycle(initialAppearance)
            val settings by generalSettingsRepository.settings.collectAsStateWithLifecycle()
            var showSplash by remember { mutableStateOf(true) }
            DaklyTheme(settings = appearance) {
                Box(Modifier.fillMaxSize()) {
                    if (lockGate.value && settings.appLockEnabled) {
                        LockGate(onUnlock = { lockGate.value = false })
                    } else {
                        DaklyNavHost(
                            startDestination = startDest,
                            openEmailId = pendingEmailId,
                            onNotificationActionConsumed = {
                                pendingEmailId = null
                                pendingNotificationAction = null
                            },
                        )
                    }
                    DaklySplashOverlay(
                        visible = showSplash,
                        onFinished = { showSplash = false },
                    )
                }
            }
        }
    }

    private fun consumeIntent(intent: Intent?) {
        intent ?: return
        val action = intent.getStringExtra(Notifier.EXTRA_NOTIFICATION_ACTION)
        val emailId = intent.getStringExtra(Notifier.EXTRA_EMAIL_ID)
        val accountId = intent.getStringExtra(Notifier.EXTRA_ACCOUNT_ID) ?: ""
        if (emailId != null) pendingEmailId = emailId
        if (action != null && emailId != null) {
            pendingNotificationAction = action
            runBlocking {
                runCatching {
                    when (NotificationAction.valueOf(action)) {
                        NotificationAction.MARK_READ -> emailRepository.setSeen(accountId, emailId, true)
                        NotificationAction.TRASH -> emailRepository.trash(accountId, emailId)
                    }
                }
            }
        }
        val data = intent.data
        if (data?.scheme == "mailto") MailtoBus.pending = data
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    /** App-lock gate: system biometric prompt with the loader centered. */
    @Composable
    private fun LockGate(onUnlock: () -> Unit) {
        LaunchedEffect(Unit) {
            if (appLockManager.canAuthenticate(this@MainActivity)) {
                appLockManager.authenticate(
                    this@MainActivity,
                    onSuccess = onUnlock,
                    onError = { onUnlock() }, // failed/cancelled: keep app usable; lock re-arms on cold start
                )
            } else {
                onUnlock()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.dakly_loader_static),
                contentDescription = "Dakly",
                modifier = Modifier.fillMaxSize(0.32f),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** Tiny bus for mailto: deep links reaching the compose screen. */
object MailtoBus {
    @Volatile var pending: android.net.Uri? = null
}

object DeviceNames {
    fun current(): String =
        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
}
