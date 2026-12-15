package cfd.invokeil.mail

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import cfd.invokeil.mail.data.local.DaklyDatabase
import cfd.invokeil.mail.notification.Notifier
import cfd.invokeil.mail.work.SyncScheduler
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class DaklyApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var syncScheduler: Lazy<SyncScheduler>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Schedule per-account periodic work for every existing account.
        appScope.launch {
            runCatching {
                val scheduler = syncScheduler.get()
                DaklyDatabase.get(this@DaklyApp).accountDao().getAll().forEach { account ->
                    notifier.ensureChannels(account.accountId)
                    scheduler.schedulePeriodicSync(account.accountId, 15)
                    scheduler.scheduleDailyUpkeep(account.accountId)
                    scheduler.scheduleOutboxSafety(account.accountId)
                }
                scheduler.scheduleDailyCleanup()
            }
        }
    }
}
