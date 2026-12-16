package com.autokeyboard.app

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.autokeyboard.engine.*
import com.autokeyboard.engine.Preferences
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@HiltAndroidApp class AutoApp : Application() {
    internal val report by lazy { ImproveReport(this) }
    @Inject lateinit var storage: dagger.Lazy<Store>
}

class ClipExpiry(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        (applicationContext as AutoApp).storage.get().expire()
        return Result.success()
    }
}

@Entity(tableName = "records")
data class Record(@PrimaryKey val id: String, val data: ByteArray,
    @ColumnInfo(defaultValue = "0") val expiry: Long = 0)

@Dao interface Records {
    @Query("SELECT * FROM records") fun watch(): Flow<List<Record>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(records: List<Record>)
    @Query("DELETE FROM records WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM records WHERE expiry > 0 AND expiry <= :now") suspend fun expire(now: Long)
    @Query("DELETE FROM records") suspend fun clear()
}

@Database(entities = [Record::class], version = 2, exportSchema = true)
abstract class LibraryDb : RoomDatabase() {
    abstract fun records(): Records
    companion object {
        val upgrade = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE records ADD COLUMN expiry INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

@Singleton class Vault @Inject constructor() {
    // Keep the existing Keystore alias and DataStore name across the TypeDot rename.
    private val alias = "AutoKeyboard.v1"
    @Synchronized private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey ?: KeyGenerator
            .getInstance(KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                    .setBlockModes(BLOCK_MODE_GCM).setKeySize(256)
                    .setEncryptionPaddings(ENCRYPTION_PADDING_NONE).build())
                generateKey()
            }
    }
    fun seal(id: String, value: String): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, key())
        updateAAD(id.toByteArray())
        iv + doFinal(value.toByteArray())
    }
    fun open(id: String, value: ByteArray): String = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, value, 0, 12))
        updateAAD(id.toByteArray())
        doFinal(value, 12, value.size - 12).decodeToString()
    }
    @Synchronized fun erase() = KeyStore.getInstance("AndroidKeyStore").apply {
        load(null); deleteEntry(alias)
    }
}

private val Context.store by preferencesDataStore("autokeyboard")
@Singleton class Store @Inject constructor(@ApplicationContext val context: Context, private val vault: Vault) {
    private val data = context.store
    private val options = byteArrayPreferencesKey("settings")
    private val records = Room.databaseBuilder(context, LibraryDb::class.java, "library.db")
        .addMigrations(LibraryDb.upgrade).build().records()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val error = MutableStateFlow("")
    val ready = MutableStateFlow(false)
    private fun read(bytes: ByteArray?) = bytes?.let {
        codec.decodeFromString<Preferences>(vault.open(options.name, it))
    } ?: Preferences()
    val prefs = data.data.map { runCatching { read(it[options]) }.getOrElse {
        error.value = "Settings unavailable. Reset app data to recover."; Preferences()
    } }.catch {
        error.value = "Cannot read settings."
        emit(Preferences())
    }.onEach { ready.value = true }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, Preferences())
    val items = records.watch().map { rows ->
        rows.mapNotNull { row -> runCatching {
            codec.decodeFromString<Item>(vault.open(row.id, row.data))
        }.getOrElse { error.value = "A library record could not be decrypted."; null } }
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, emptyList())
    fun task(block: suspend () -> Unit) = scope.launch {
        try { block() } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error.value = "Could not update encrypted storage." }
    }
    suspend fun expire() = records.expire(System.currentTimeMillis())
    init { task { expire() } }
    suspend fun change(transform: (Preferences) -> Preferences) {
        data.edit { it[options] = vault.seal(options.name, codec.encodeToString(transform(read(it[options])))) }
    }
    fun update(transform: (Preferences) -> Preferences) = task { change(transform) }
    suspend fun configure(c: ProviderConfig, key: String? = null) {
        data.edit {
            val k = byteArrayPreferencesKey("key.${c.id}")
            val previous = read(it[options])
            if (previous.config(c.id).endpoint != c.endpoint || key == "") it.remove(k)
            if (!key.isNullOrBlank()) it[k] = vault.seal(k.name, key.trim())
            it[options] = vault.seal(options.name, codec.encodeToString(previous.withConfig(c)))
        }
    }
    suspend fun key(id: String): String {
        val k = byteArrayPreferencesKey("key.$id")
        return data.data.first()[k]?.let { vault.open(k.name, it) }.orEmpty()
    }
    suspend fun saveAll(entries: List<Item>) {
        val p = prefs.value
        records.put(entries.map {
            val expires = if (it.kind == Kind.Clip && !it.pinned) it.created + p.expireHours * 3600000L else 0L
            Record(it.id, vault.seal(it.id, codec.encodeToString(it)), expires)
        })
        if (entries.any { it.kind == Kind.Clip && !it.pinned }) {
            val work = OneTimeWorkRequestBuilder<ClipExpiry>()
                .setInitialDelay(p.expireHours.toLong(),TimeUnit.HOURS).addTag("expire-clips").build()
            WorkManager.getInstance(context).enqueue(work)
        }
    }
    fun save(item: Item) = task { saveAll(listOf(item)) }
    fun delete(item: Item) = task { records.delete(item.id) }
    fun clear(kind: Kind) = task { items.value.filter { it.kind == kind }.forEach { records.delete(it.id) } }
    fun erase() = task {
        (context.applicationContext as AutoApp).report.clear()
        WorkManager.getInstance(context).cancelAllWorkByTag("expire-clips")
        data.edit { it.clear() }
        records.clear()
        vault.erase()
        error.value = ""
    }
}
