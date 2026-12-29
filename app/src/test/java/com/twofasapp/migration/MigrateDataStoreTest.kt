package com.twofasapp.migration

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.storage.KeyType
import com.twofasapp.common.storage.PrefNullable
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.KeyStore
import javax.crypto.spec.SecretKeySpec

class MigrateDataStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var dataStoreOwner: DataStoreOwner
    private lateinit var context: Context
    private lateinit var dataDir: File
    private lateinit var databaseFile: File
    private lateinit var keyStore: KeyStore
    private lateinit var masterKey: MasterKey
    private var encryptedPrefsCreateCalls = 0

    private val packageName = "com.twofasapp"
    private val plainPrefsName = "${packageName}_preferences"
    private val encryptedPrefsName = "${packageName}_preferences_encrypted"
    private val securePrefsName = "SecurePreferences"

    private val dataStoreSecretKey = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(UnconfinedTestDispatcher() + Job())
        dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("test.preferences_pb") },
        )
        dataStoreOwner = object : DataStoreOwner {
            override val dataStore: DataStore<Preferences> = this@MigrateDataStoreTest.dataStore
            override val json: Json = Json { ignoreUnknownKeys = true }
        }
        dataDir = tempFolder.newFolder("dataDir")
        databaseFile = File(tempFolder.root, "databases/database-2fas")
        encryptedPrefsCreateCalls = 0

        context = mockk {
            every { packageName } returns this@MigrateDataStoreTest.packageName
            every { dataDir } returns this@MigrateDataStoreTest.dataDir
            every { getDatabasePath("database-2fas") } returns databaseFile
            every { getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
        }
        every { context.applicationContext } returns context

        keyStore = mockk {
            every { load(null) } returns Unit
            every { getKey("twofasapp_datastore_key", null) } returns dataStoreSecretKey
        }
        mockkStatic(KeyStore::class)
        every { KeyStore.getInstance("AndroidKeyStore") } returns keyStore

        masterKey = mockk()
        mockkConstructor(MasterKey.Builder::class)
        every { anyConstructed<MasterKey.Builder>().setUserAuthenticationRequired(any()) } answers { self as MasterKey.Builder }
        every { anyConstructed<MasterKey.Builder>().setRequestStrongBoxBacked(any()) } answers { self as MasterKey.Builder }
        every { anyConstructed<MasterKey.Builder>().setKeyScheme(any()) } answers { self as MasterKey.Builder }
        every { anyConstructed<MasterKey.Builder>().build() } returns masterKey

        mockkStatic(EncryptedSharedPreferences::class)
    }

    @After
    fun tearDown() {
        unmockkAll()
        dataStoreScope.cancel()
    }

    @Test
    fun `migrates legacy prefs via getSharedPreferences even when dataDir does not contain shared_prefs xml`() = runTest {
        createDatabaseFile()
        val plainPrefs = FakeSharedPreferences(
            mapOf(
                "showOnboardWarning" to false,
                "hideCodes" to true,
                "lockStatus" to "PIN_LOCK",
            ),
        )
        val encryptedPrefs = FakeSharedPreferences(
            mapOf(
                "databaseMasterKey" to "legacy-master-key",
                "remoteBackupKey" to "backup-key",
            ),
        )
        val securePrefs = FakeSharedPreferences(
            mapOf("pinSecured" to "encrypted-pin"),
        )
        stubSharedPreferences(plainPrefs, encryptedPrefs, securePrefs)
        stubEncryptedSharedPreferences(encryptedPrefs)

        File(dataDir, "shared_prefs/$plainPrefsName.xml").exists() shouldBe false
        File(dataDir, "shared_prefs/$encryptedPrefsName.xml").exists() shouldBe false
        File(dataDir, "shared_prefs/$securePrefsName.xml").exists() shouldBe false

        createMigrateDataStore(secureStorageDecryptor = { "1234" }).invoke()

        val prefs = dataStore.data.first()
        prefs[booleanPreferencesKey("migratedToDataStore")] shouldBe true
        prefs[booleanPreferencesKey("onboardingDisplayed")] shouldBe true
        prefs[booleanPreferencesKey("hideCodes")] shouldBe true
        readEncrypted("databaseMasterKey") shouldBe "legacy-master-key"
        readEncrypted("remoteBackupKey") shouldBe "backup-key"
        readEncrypted("lockMethod") shouldBe "Pin"
        readEncrypted("pinSecured") shouldBe "1234"
    }

    @Test
    fun `recovers databaseMasterKey when already marked migrated but key is missing and database exists`() = runTest {
        createDatabaseFile()
        dataStore.edit { it[booleanPreferencesKey("migratedToDataStore")] = true }

        val plainPrefs = FakeSharedPreferences(mapOf("hideCodes" to true))
        val encryptedPrefs = FakeSharedPreferences(mapOf("databaseMasterKey" to "recovered-key"))
        stubSharedPreferences(plainPrefs = plainPrefs, encryptedPrefs = encryptedPrefs)
        stubEncryptedSharedPreferences(encryptedPrefs)

        createMigrateDataStore().invoke()

        val prefs = dataStore.data.first()
        prefs[booleanPreferencesKey("migratedToDataStore")] shouldBe true
        prefs[booleanPreferencesKey("hideCodes")] shouldBe true
        readEncrypted("databaseMasterKey") shouldBe "recovered-key"
    }

    @Test
    fun `skips migration when already migrated and databaseMasterKey is present`() = runTest {
        createDatabaseFile()
        dataStore.edit {
            it[booleanPreferencesKey("migratedToDataStore")] = true
            it[stringPreferencesKey("databaseMasterKey")] = "existing-encrypted-key"
        }

        createMigrateDataStore().invoke()

        verify(exactly = 0) { context.getSharedPreferences(any(), any()) }
        encryptedPrefsCreateCalls shouldBe 0
    }

    @Test
    fun `marks migrated on fresh install without opening encrypted shared preferences`() = runTest {
        createMigrateDataStore().invoke()

        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe true
        encryptedPrefsCreateCalls shouldBe 0
    }

    @Test
    fun `fails without setting migrated flag when database exists and databaseMasterKey is missing from legacy prefs`() = runTest {
        createDatabaseFile()
        val encryptedPrefs = FakeSharedPreferences(mapOf("remoteBackupKey" to "backup-key"))
        stubSharedPreferences(encryptedPrefs = encryptedPrefs)
        stubEncryptedSharedPreferences(encryptedPrefs)

        val error = shouldThrow<IllegalStateException> {
            createMigrateDataStore().invoke()
        }

        error.message shouldContain "Legacy encrypted preferences exist, but databaseMasterKey entry is missing."
        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe null
    }

    @Test
    fun `fails with missing legacy prefs reason when database exists and legacy encrypted prefs are empty`() = runTest {
        createDatabaseFile()

        val error = shouldThrow<IllegalStateException> {
            createMigrateDataStore().invoke()
        }

        error.message shouldContain "Legacy encrypted preferences are missing or empty."
        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe null
    }

    @Test
    fun `migrates databaseMasterKey before secure storage so pin migration error does not block key migration`() = runTest {
        createDatabaseFile()
        val encryptedPrefs = FakeSharedPreferences(mapOf("databaseMasterKey" to "legacy-master-key"))
        val securePrefs = FakeSharedPreferences(mapOf("pinSecured" to "encrypted-pin"))
        stubSharedPreferences(encryptedPrefs = encryptedPrefs, securePrefs = securePrefs)
        stubEncryptedSharedPreferences(encryptedPrefs)

        val error = shouldThrow<IllegalStateException> {
            createMigrateDataStore(secureStorageDecryptor = { error("Keystore RSA failure") }).invoke()
        }

        error.message shouldBe "Keystore RSA failure"
        readEncrypted("databaseMasterKey") shouldBe "legacy-master-key"
        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe null
    }

    private fun createMigrateDataStore(
        secureStorageDecryptor: (String) -> String = { it },
    ): MigrateDataStore {
        return spyk(MigrateDataStore(context, dataStoreOwner), recordPrivateCalls = true).also { migrate ->
            every { migrate["decryptSecureStorageValue"](any<String>()) } answers {
                secureStorageDecryptor(firstArg())
            }
        }
    }

    private fun createDatabaseFile() {
        databaseFile.parentFile?.mkdirs()
        databaseFile.writeText("placeholder-db")
    }

    private suspend fun readEncrypted(key: String): String? {
        return PrefNullable<String>(
            owner = dataStoreOwner,
            keyName = key,
            keyType = KeyType.String,
            encrypted = true,
        ).get()
    }

    private fun stubSharedPreferences(
        plainPrefs: SharedPreferences = FakeSharedPreferences(),
        encryptedPrefs: SharedPreferences = FakeSharedPreferences(),
        securePrefs: SharedPreferences = FakeSharedPreferences(),
    ) {
        every { context.getSharedPreferences(plainPrefsName, Context.MODE_PRIVATE) } returns plainPrefs
        every { context.getSharedPreferences(encryptedPrefsName, Context.MODE_PRIVATE) } returns encryptedPrefs
        every { context.getSharedPreferences(securePrefsName, Context.MODE_PRIVATE) } returns securePrefs
    }

    private fun stubEncryptedSharedPreferences(encryptedPrefs: SharedPreferences) {
        every {
            EncryptedSharedPreferences.create(
                context,
                encryptedPrefsName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } answers {
            encryptedPrefsCreateCalls++
            encryptedPrefs
        }
    }

    private class FakeSharedPreferences(
        private val values: Map<String, Any?> = emptyMap(),
    ) : SharedPreferences {
        override fun getAll(): Map<String, *> = values
        override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = error("unused")
        override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = values.containsKey(key)
        override fun edit(): SharedPreferences.Editor = error("unused")
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}