package com.twofasapp.migration

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.twofasapp.common.storage.DataStoreOwner
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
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

class MigrateDataStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var dataStoreOwner: DataStoreOwner
    private lateinit var context: Context
    private lateinit var dataDir: File
    private lateinit var databaseFile: File
    private lateinit var writtenEncrypted: MutableMap<String, String>
    private var encryptedPrefsProviderCalls = 0

    private val packageName = "com.twofasapp"
    private val plainPrefsName = "${packageName}_preferences"
    private val encryptedPrefsName = "${packageName}_preferences_encrypted"
    private val securePrefsName = "SecurePreferences"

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
        writtenEncrypted = mutableMapOf()
        encryptedPrefsProviderCalls = 0

        context = mockk {
            every { packageName } returns this@MigrateDataStoreTest.packageName
            every { dataDir } returns this@MigrateDataStoreTest.dataDir
            every { getDatabasePath("database-2fas") } returns databaseFile
            every { getSharedPreferences(any(), any()) } returns FakeSharedPreferences()
        }
    }

    @After
    fun tearDown() {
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

        File(dataDir, "shared_prefs/$plainPrefsName.xml").exists() shouldBe false
        File(dataDir, "shared_prefs/$encryptedPrefsName.xml").exists() shouldBe false
        File(dataDir, "shared_prefs/$securePrefsName.xml").exists() shouldBe false

        val migrate = createMigrateDataStore(
            encryptedPrefs = encryptedPrefs,
            secureStorageDecryptor = { "decrypted-pin" },
        )

        migrate.invoke()

        val prefs = dataStore.data.first()
        prefs[booleanPreferencesKey("migratedToDataStore")] shouldBe true
        prefs[booleanPreferencesKey("onboardingDisplayed")] shouldBe true
        prefs[booleanPreferencesKey("hideCodes")] shouldBe true
        writtenEncrypted["databaseMasterKey"] shouldBe "legacy-master-key"
        writtenEncrypted["remoteBackupKey"] shouldBe "backup-key"
        writtenEncrypted["lockMethod"] shouldBe "Pin"
        writtenEncrypted["pinSecured"] shouldBe "decrypted-pin"
    }

    @Test
    fun `recovers databaseMasterKey when already marked migrated but key is missing and database exists`() = runTest {
        createDatabaseFile()
        dataStore.edit { it[booleanPreferencesKey("migratedToDataStore")] = true }

        val plainPrefs = FakeSharedPreferences(mapOf("hideCodes" to true))
        val encryptedPrefs = FakeSharedPreferences(mapOf("databaseMasterKey" to "recovered-key"))
        stubSharedPreferences(plainPrefs = plainPrefs, encryptedPrefs = encryptedPrefs)

        val migrate = createMigrateDataStore(encryptedPrefs = encryptedPrefs)

        migrate.invoke()

        val prefs = dataStore.data.first()
        prefs[booleanPreferencesKey("migratedToDataStore")] shouldBe true
        prefs[booleanPreferencesKey("hideCodes")] shouldBe true
        writtenEncrypted["databaseMasterKey"] shouldBe "recovered-key"
    }

    @Test
    fun `skips migration when already migrated and databaseMasterKey is present`() = runTest {
        createDatabaseFile()
        dataStore.edit {
            it[booleanPreferencesKey("migratedToDataStore")] = true
            it[stringPreferencesKey("databaseMasterKey")] = "existing-encrypted-key"
        }

        val migrate = createMigrateDataStore()

        migrate.invoke()

        verify(exactly = 0) { context.getSharedPreferences(any(), any()) }
        encryptedPrefsProviderCalls shouldBe 0
    }

    @Test
    fun `marks migrated on fresh install without opening encrypted shared preferences`() = runTest {
        val migrate = createMigrateDataStore()

        migrate.invoke()

        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe true
        encryptedPrefsProviderCalls shouldBe 0
    }

    @Test
    fun `fails without setting migrated flag when database exists and databaseMasterKey is missing from legacy prefs`() = runTest {
        createDatabaseFile()
        val encryptedPrefs = FakeSharedPreferences(mapOf("remoteBackupKey" to "backup-key"))
        stubSharedPreferences(encryptedPrefs = encryptedPrefs)

        val migrate = createMigrateDataStore(encryptedPrefs = encryptedPrefs)

        val error = shouldThrow<IllegalStateException> {
            migrate.invoke()
        }

        error.message shouldContain "databaseMasterKey"
        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe null
    }

    @Test
    fun `migrates databaseMasterKey before secure storage so pin migration error does not block key migration`() = runTest {
        createDatabaseFile()
        val encryptedPrefs = FakeSharedPreferences(mapOf("databaseMasterKey" to "legacy-master-key"))
        val securePrefs = FakeSharedPreferences(mapOf("pinSecured" to "encrypted-pin"))
        stubSharedPreferences(encryptedPrefs = encryptedPrefs, securePrefs = securePrefs)

        val migrate = createMigrateDataStore(
            encryptedPrefs = encryptedPrefs,
            secureStorageDecryptor = { error("Keystore RSA failure") },
        )

        val error = shouldThrow<IllegalStateException> {
            migrate.invoke()
        }

        error.message shouldBe "Keystore RSA failure"
        writtenEncrypted["databaseMasterKey"] shouldBe "legacy-master-key"
        dataStore.data.first()[booleanPreferencesKey("migratedToDataStore")] shouldBe null
    }

    private fun createDatabaseFile() {
        databaseFile.parentFile?.mkdirs()
        databaseFile.writeText("placeholder-db")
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

    private fun createMigrateDataStore(
        encryptedPrefs: SharedPreferences = FakeSharedPreferences(),
        secureStorageDecryptor: (String) -> String = { it },
    ): MigrateDataStore {
        return MigrateDataStore(
            context = context,
            dataStoreOwner = dataStoreOwner,
            encryptedPrefsProvider = {
                encryptedPrefsProviderCalls++
                encryptedPrefs
            },
            encryptedPrefWriter = { key, value ->
                writtenEncrypted[key] = value
                dataStore.edit { it[stringPreferencesKey(key)] = "enc:$value" }
            },
            secureStorageDecryptor = secureStorageDecryptor,
        )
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