package cfd.invokeil.mail.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.WorkManager
import cfd.invokeil.mail.core.datastore.AppScope
import cfd.invokeil.mail.core.network.Http
import cfd.invokeil.mail.data.repository.AttachmentReader
import cfd.invokeil.mail.data.repository.AttachmentRepository
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import cfd.invokeil.mail.data.remote.rest.MailflareRest
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

private val Context.generalDataStore: DataStore<Preferences> by preferencesDataStore(name = "dakly_settings")

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideHttp(): Http = Http()

    @Provides
    @Singleton
    fun provideJmapClient(http: Http): JmapClient = JmapClient(http)

    @Provides
    @Singleton
    fun provideRest(http: Http): MailflareRest = MailflareRest(http)

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.generalDataStore

    @Provides
    @Singleton
    @AppScope
    fun provideAppScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)

    @Provides
    @Singleton
    fun provideAttachmentReader(impl: AttachmentRepository): AttachmentReader = impl
}
