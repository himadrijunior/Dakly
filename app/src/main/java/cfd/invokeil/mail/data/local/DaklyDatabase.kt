package cfd.invokeil.mail.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import cfd.invokeil.mail.core.network.Http
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

@Database(
    entities = [
        AccountEntity::class,
        MailboxEntity::class,
        EmailEntity::class,
        EmailMailboxXref::class,
        ThreadEntity::class,
        IdentityEntity::class,
        OutboxEntity::class,
        PendingActionEntity::class,
        SyncStateEntity::class,
        EmailFtsEntity::class,
    ],
    // v2: bump from v1 so older dev builds (same declared v1, different entity
    // schema → Room identity-hash mismatch = startup IllegalStateException loop)
    // take the destructive-migration path and rebuild cleanly instead of crashing.
    version = 2,
    exportSchema = false,
)
abstract class DaklyDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun mailboxDao(): MailboxDao
    abstract fun emailDao(): EmailDao
    abstract fun threadDao(): ThreadDao
    abstract fun identityDao(): IdentityDao
    abstract fun outboxDao(): OutboxDao
    abstract fun pendingActionDao(): PendingActionDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        @Volatile private var instance: DaklyDatabase? = null

        fun get(context: Context): DaklyDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, DaklyDatabase::class.java, "dakly.db")
                .fallbackToDestructiveMigration() // v1: schema 1 only; see DECISIONS.md
                .build()
                .also { instance = it }
        }
    }
}

/** Plain JSON encoder for the payload columns. */
object DbJson {
    val json: Json = Http.json
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DbScope

@Module
@InstallIn(SingletonComponent::class)
object LocalDataModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DaklyDatabase = DaklyDatabase.get(context)

    @Provides fun accountDao(db: DaklyDatabase): AccountDao = db.accountDao()
    @Provides fun mailboxDao(db: DaklyDatabase): MailboxDao = db.mailboxDao()
    @Provides fun emailDao(db: DaklyDatabase): EmailDao = db.emailDao()
    @Provides fun threadDao(db: DaklyDatabase): ThreadDao = db.threadDao()
    @Provides fun identityDao(db: DaklyDatabase): IdentityDao = db.identityDao()
    @Provides fun outboxDao(db: DaklyDatabase): OutboxDao = db.outboxDao()
    @Provides fun pendingActionDao(db: DaklyDatabase): PendingActionDao = db.pendingActionDao()
    @Provides fun syncStateDao(db: DaklyDatabase): SyncStateDao = db.syncStateDao()

    /** Attachment/blob cache dir. */
    @Provides
    @Singleton
    @AttachmentDir
    fun provideAttachmentDir(@ApplicationContext context: Context): File =
        File(context.filesDir, "attachments").apply { mkdirs() }
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AttachmentDir
