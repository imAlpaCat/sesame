package io.github.imalpacat.sesame.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import io.github.imalpacat.sesame.core.flow.Ledger
import io.github.imalpacat.sesame.core.flow.LedgerStore
import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.core.state.Problem
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

enum class ThemeChoice { System, Light, Dark }

/** How a verification code is allowed to reach the app. */
enum class CodeAccess {
    /** Google Play services shows one message and asks each time. No SMS permission. */
    AskEachTime,

    /** RECEIVE_SMS, listened to only while a code is expected. Needed for sign-in with the phone in a pocket. */
    HandsFree
}

/**
 * Everything the app remembers. One document, so an update is atomic and "erase everything" is one write.
 * New fields need defaults: that is the whole migration story for additive changes. [schema] is for the rest.
 */
@Serializable
data class AppData(
    val schema: Int = 1,
    val onboarded: Boolean = false,
    val networkName: String? = null,
    /** Encrypted with an Android Keystore key, see [PhoneVault]. */
    val sealedPhone: String? = null,
    val trust: PortalTrust? = null,
    /** Salted hashes of guest-network attributes, see NetworkFingerprint. */
    val knownNetworks: List<String> = emptyList(),
    val fingerprintSalt: String? = null,
    val automatic: Boolean = true,
    val codeAccess: CodeAccess = CodeAccess.AskEachTime,
    val theme: ThemeChoice = ThemeChoice.System,
    val notifySuccess: Boolean = true,
    /** Chinese is preset once; after that the language belongs to the user and the system settings. */
    val languagePreset: Boolean = false,
    val ledger: Ledger = Ledger(),
    val history: List<HistoryEntry> = emptyList()
)

@Serializable
enum class HistoryKind { SignedIn, FoundOnline, Expired, CodeRequested, Failed }

@Serializable
data class HistoryEntry(
    val wallMillis: Long,
    val kind: HistoryKind,
    val automatic: Boolean,
    val problem: Problem? = null,
    /** How long the sign-in took, for [HistoryKind.SignedIn]. */
    val seconds: Int? = null
)

class AppStore(context: Context) : LedgerStore {
    private val store: DataStore<AppData> = DataStoreFactory.create(
        serializer = JsonSerializer(AppData.serializer(), AppData()),
        // An unreadable file cannot be repaired; starting over beats crashing on every launch.
        corruptionHandler = ReplaceFileCorruptionHandler { AppData() },
        produceFile = { context.dataStoreFile("sesame.json") }
    )

    val data: Flow<AppData> = store.data

    suspend fun current(): AppData = data.first()

    suspend fun edit(transform: (AppData) -> AppData) {
        store.updateData { transform(it) }
    }

    /** Forgets the user but keeps harmless preferences such as the theme. */
    suspend fun erasePersonalData() = edit { AppData(theme = it.theme, languagePreset = it.languagePreset) }

    suspend fun addHistory(entry: HistoryEntry) = edit { current ->
        // Finding the network online many times a day is not news.
        if (entry.kind == HistoryKind.FoundOnline && current.history.firstOrNull()?.kind in quiet) {
            current
        } else {
            current.copy(history = (listOf(entry) + current.history).take(MAX_HISTORY))
        }
    }

    override suspend fun read(): Ledger = data.map { it.ledger }.first()

    override suspend fun update(transform: (Ledger) -> Ledger) = edit { it.copy(ledger = transform(it.ledger)) }

    private companion object {
        /** Room for a week of several sign-ins a day, three entries each. */
        const val MAX_HISTORY = 150
        val quiet = setOf(HistoryKind.FoundOnline, HistoryKind.SignedIn)
    }
}

private class JsonSerializer<T>(private val type: KSerializer<T>, override val defaultValue: T) : Serializer<T> {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    override suspend fun readFrom(input: InputStream): T = try {
        json.decodeFromString(type, input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw androidx.datastore.core.CorruptionException("Unreadable settings", e)
    }

    override suspend fun writeTo(t: T, output: OutputStream) = output.write(json.encodeToString(type, t).encodeToByteArray())
}
