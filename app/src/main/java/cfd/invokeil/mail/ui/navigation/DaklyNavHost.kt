package cfd.invokeil.mail.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import cfd.invokeil.mail.MainActivity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.feature.calendar.CalendarScreen
import cfd.invokeil.mail.feature.calendar.EventDetailScreen
import cfd.invokeil.mail.feature.compose.ComposeScreen
import cfd.invokeil.mail.feature.contacts.ContactDetailScreen
import cfd.invokeil.mail.feature.contacts.ContactsScreen
import cfd.invokeil.mail.feature.devices.DevicesScreen
import cfd.invokeil.mail.feature.devices.ReAuthScreen
import cfd.invokeil.mail.feature.drafts.DraftsOutboxScreen
import cfd.invokeil.mail.feature.inbox.InboxScreen
import cfd.invokeil.mail.feature.inbox.InboxViewModel
import cfd.invokeil.mail.feature.message.AttachmentViewerScreen
import cfd.invokeil.mail.feature.message.MessageDetailScreen
import cfd.invokeil.mail.feature.onboarding.FirstSyncScreen
import cfd.invokeil.mail.feature.onboarding.OnboardingViewModel
import cfd.invokeil.mail.feature.onboarding.ServerSetupScreen
import cfd.invokeil.mail.feature.onboarding.SignInScreen
import cfd.invokeil.mail.feature.onboarding.TwoFactorScreen
import cfd.invokeil.mail.feature.onboarding.WelcomeScreen
import cfd.invokeil.mail.feature.search.SearchScreen
import cfd.invokeil.mail.feature.settings.*
import cfd.invokeil.mail.feature.ai.AiAssistantScreen
import cfd.invokeil.mail.feature.booking.BookingScreen
import cfd.invokeil.mail.feature.drive.DriveFileDetailScreen
import cfd.invokeil.mail.feature.drive.DriveScreen
import cfd.invokeil.mail.feature.zeroaccess.ZeroAccessScreen
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Single-activity navigation graph (IMPLEMENTATION_NOTES §3). Bottom-nav
 * destinations live inside InboxScreen-level tabs; sheets are in-place.
 */
@Composable
fun DaklyNavHost(
    startDestination: AccountRepository.StartDest,
    openEmailId: String?,
    onNotificationActionConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    val x = LocalDaklyExtraColors.current

    Box(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
        NavHost(
            navController = navController,
            startDestination = Routes.forStart(startDestination),
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Start,
                    tween(280, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(220))
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Start,
                    tween(280, easing = FastOutSlowInEasing),
                ) { it / 4 } + fadeOut(tween(180))
            },
            popEnterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.End,
                    tween(280, easing = FastOutSlowInEasing),
                ) { it / 4 } + fadeIn(tween(220))
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.End,
                    tween(280, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(180))
            },
        ) {
            // ------------------------------------------------ onboarding
            // OnboardingViewModel is scoped to the ACTIVITY (explicit owner) so
            // server-setup, sign-in, 2FA and first-sync share ONE instance.
            // Plain hiltViewModel() scopes to each NavBackStackEntry, which gave
            // sign-in a fresh VM with an empty serverUrl → "Enter your server
            // address." error even after the server was verified on step 1.
            composable(Routes.WELCOME) {
                WelcomeScreen(navController)
            }
            composable(Routes.SERVER_SETUP) {
                val vm: OnboardingViewModel = hiltViewModel(LocalContext.current as ComponentActivity)
                ServerSetupScreen(navController, vm)
            }
            composable(Routes.SIGN_IN) {
                val vm: OnboardingViewModel = hiltViewModel(LocalContext.current as ComponentActivity)
                SignInScreen(navController, vm)
            }
            composable(Routes.TWO_FACTOR) {
                val vm: OnboardingViewModel = hiltViewModel(LocalContext.current as ComponentActivity)
                TwoFactorScreen(navController, vm)
            }
            composable(Routes.FIRST_SYNC) {
                val vm: OnboardingViewModel = hiltViewModel(LocalContext.current as ComponentActivity)
                FirstSyncScreen(navController, vm)
            }
            // ------------------------------------------------ mail core
            composable(Routes.INBOX) {
                val vm: InboxViewModel = hiltViewModel()
                InboxScreen(navController, vm)
            }
            composable(
                Routes.MESSAGE_DETAIL,
                arguments = listOf(navArgument("emailId") { type = NavType.StringType }),
            ) { entry ->
                val emailId = entry.arguments?.getString("emailId") ?: return@composable
                MessageDetailScreen(navController, emailId)
            }
            composable(
                Routes.COMPOSE,
                enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(200)) },
                popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(260, easing = FastOutSlowInEasing)) + fadeOut(tween(180)) },
            ) {
                ComposeScreen(navController, replyToEmailId = null, mode = "new")
            }
            composable(
                Routes.COMPOSE_REPLY,
                arguments = listOf(
                    navArgument("emailId") { type = NavType.StringType },
                    navArgument("mode") { type = NavType.StringType; defaultValue = "reply" },
                ),
            ) { entry ->
                ComposeScreen(
                    navController,
                    replyToEmailId = entry.arguments?.getString("emailId"),
                    mode = entry.arguments?.getString("mode") ?: "reply",
                )
            }
            composable(Routes.SEARCH) { SearchScreen(navController) }
            composable(Routes.DRAFTS_OUTBOX) { DraftsOutboxScreen(navController) }
            composable(
                Routes.ATTACHMENT_VIEWER,
                arguments = listOf(
                    navArgument("emailId") { type = NavType.StringType },
                    navArgument("attachmentName") { type = NavType.StringType },
                ),
            ) { entry ->
                AttachmentViewerScreen(
                    navController,
                    entry.arguments?.getString("emailId") ?: "",
                    entry.arguments?.getString("attachmentName") ?: "",
                )
            }
            // ------------------------------------------------ settings
            composable(Routes.SETTINGS) { SettingsHomeScreen(navController) }
            composable(Routes.IDENTITIES) { IdentityScreen(navController) }
            composable(Routes.SYNC_STORAGE) { SyncStorageScreen(navController) }
            composable(Routes.PRIVACY) { PrivacySecurityScreen(navController) }
            composable(Routes.DEVICES) { DevicesScreen(navController) }
            composable(Routes.RE_AUTH) { ReAuthScreen(navController, standalone = true) }
            composable(Routes.ZERO_ACCESS) { ZeroAccessScreen(navController) }
            composable(Routes.NOTIFICATIONS) { NotificationsScreen(navController) }
            composable(Routes.APPEARANCE) { AppearanceStudioScreen(navController) }
            composable(Routes.ABOUT) { AboutScreen(navController) }
            // ------------------------------------------------ platform (feature-detected / upcoming)
            composable(Routes.CALENDAR) { CalendarScreen(navController) }
            composable(
                Routes.EVENT_DETAIL,
                arguments = listOf(navArgument("eventId") { type = NavType.StringType }),
            ) { entry ->
                EventDetailScreen(navController, entry.arguments?.getString("eventId") ?: "")
            }
            composable(Routes.CONTACTS) { ContactsScreen(navController) }
            composable(
                Routes.CONTACT_DETAIL,
                arguments = listOf(navArgument("contactId") { type = NavType.StringType }),
            ) { entry ->
                ContactDetailScreen(navController, entry.arguments?.getString("contactId") ?: "")
            }
            composable(Routes.DRIVE) { DriveScreen(navController) }
            composable(
                Routes.DRIVE_FILE,
                arguments = listOf(navArgument("fileId") { type = NavType.StringType }),
            ) { entry ->
                DriveFileDetailScreen(navController, entry.arguments?.getString("fileId") ?: "")
            }
            composable(Routes.BOOKING) { BookingScreen(navController) }
            composable(Routes.ADMIN) { AdminScreen(navController) }
            composable(Routes.AI) { AiAssistantScreen(navController) }
        }

        // Deep link from a notification tap: open the message once inbox is ready.
        if (openEmailId != null) {
            LaunchedEffect(openEmailId) {
                runCatching {
                    navController.navigate(Routes.messageDetail(openEmailId)) {
                        launchSingleTop = true
                    }
                }
                onNotificationActionConsumed()
            }
        }

        // mailto: deep link → compose
        cfd.invokeil.mail.MailtoBus.pending?.let { uri ->
            LaunchedEffect(uri) {
                runCatching { navController.navigate(Routes.COMPOSE) }
                cfd.invokeil.mail.MailtoBus.pending = null
            }
        }

    }
}
