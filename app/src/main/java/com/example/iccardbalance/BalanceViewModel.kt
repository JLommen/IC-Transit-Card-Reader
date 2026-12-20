package com.example.iccardbalance

import android.content.ContentResolver
import android.net.Uri
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.NfcF
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.iccardbalance.export.CardDataCsv
import com.example.iccardbalance.felica.CardDump
import com.example.iccardbalance.felica.CardDumper
import com.example.iccardbalance.felica.FelicaTransport
import com.example.iccardbalance.felica.NfcFTransport
import com.example.iccardbalance.transit.CardReading
import com.example.iccardbalance.transit.TransitCardException
import com.example.iccardbalance.transit.TransitCardReader
import com.example.iccardbalance.transit.TransitReadFailure
import com.example.iccardbalance.transit.TransitServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean

/** The visible screen. It also decides how much of a tapped card is read. */
enum class Screen { Balance, CardData }

enum class NfcAvailability { Ready, Disabled, Unavailable }

enum class ReadError { CardRemoved, NotTransitCard, NoBalance, Communication }

sealed interface ReadStatus {
    data object Idle : ReadStatus
    data object Reading : ReadStatus
    data class Failed(val error: ReadError) : ReadStatus
}

data class ReadResult(val reading: CardReading, val readAt: LocalDateTime)

data class CardDataResult(
    val dump: CardDump,
    val readAt: LocalDateTime,
    val durationMs: Long,
    /** See [CardDataCsv.checksum]. */
    val sha256: String,
)

data class UiState(
    val screen: Screen = Screen.Balance,
    val nfc: NfcAvailability = NfcAvailability.Ready,
    val status: ReadStatus = ReadStatus.Idle,
    /** The last successful read. Kept when a later read fails (docs/user-experience.md, principle 3). */
    val result: ReadResult? = null,
    /** The last successful full read, kept in the same way. */
    val cardData: CardDataResult? = null,
)

/** One-off signals for the UI, such as haptics. */
enum class ReadFeedback { Success, Failure }

class BalanceViewModel : ViewModel() {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _feedback = Channel<ReadFeedback>(Channel.BUFFERED)
    val feedback: Flow<ReadFeedback> = _feedback.receiveAsFlow()

    private val _exportSucceeded = Channel<Boolean>(Channel.BUFFERED)
    /** One value per finished export. */
    val exportSucceeded: Flow<Boolean> = _exportSucceeded.receiveAsFlow()

    private val reading = AtomicBoolean(false)

    @Volatile private var lastSuccessId: ByteArray? = null
    @Volatile private var lastSuccessAt = 0L

    fun setNfcAvailability(availability: NfcAvailability) {
        _state.update { it.copy(nfc = availability) }
    }

    fun showScreen(screen: Screen) {
        lastSuccessId = null // the other screen reads different data, so the same card is not a repeat
        _state.update {
            // An error belongs to the screen it happened on.
            it.copy(screen = screen, status = if (it.status is ReadStatus.Failed) ReadStatus.Idle else it.status)
        }
    }

    /** Writes the last full read to [destination], a file the user just chose. */
    fun exportCardData(resolver: ContentResolver, destination: Uri) {
        // Null if Android restarted the app while the file picker was open: results live in memory only.
        val dump = _state.value.cardData?.dump
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = runCatching {
                checkNotNull(dump) { "No card data to export" }
                // "wt" also truncates, in case the user picked an existing, longer file.
                val stream = resolver.openOutputStream(destination, "wt") ?: throw IOException("Couldn't open file")
                stream.use { it.write(CardDataCsv.format(dump).toByteArray()) }
            }
            outcome.onFailure { Log.w(TAG, "Export failed", it) }
            _exportSucceeded.send(outcome.isSuccess)
        }
    }

    /**
     * Reads as much of [tag] as the visible screen needs and publishes the outcome. Blocks while
     * talking to the card, so call it from a background thread (the NFC reader callback already runs on one).
     */
    fun readTag(tag: Tag) {
        if (!reading.compareAndSet(false, true)) return // one read at a time
        try {
            if (isRepeatOfLastSuccess(tag)) return
            _state.update { it.copy(status = ReadStatus.Reading) }
            val screen = _state.value.screen
            val startedAt = SystemClock.elapsedRealtime()
            val outcome = runCatching { readFor(screen, tag) }
            outcome.onSuccess { addResult ->
                lastSuccessAt = SystemClock.elapsedRealtime()
                // Not if the user switched screens meanwhile: the new screen still needs its own read.
                lastSuccessId = tag.id.takeIf { _state.value.screen == screen }
                Log.d(TAG, "$screen read took ${lastSuccessAt - startedAt} ms")
                _state.update { addResult(it).copy(status = ReadStatus.Idle) }
                _feedback.trySend(ReadFeedback.Success)
            }
            outcome.onFailure { e ->
                Log.w(TAG, "Card read failed", e)
                _state.update { it.copy(status = ReadStatus.Failed(e.toReadError())) }
                _feedback.trySend(ReadFeedback.Failure)
            }
        } finally {
            reading.set(false)
        }
    }

    /**
     * True if this is the card we just read, reported again within [DUPLICATE_WINDOW_MS]. Happens when a
     * tap opens the app and reader mode then rediscovers the card still lying on the phone.
     */
    private fun isRepeatOfLastSuccess(tag: Tag): Boolean =
        tag.id.contentEquals(lastSuccessId) &&
            SystemClock.elapsedRealtime() - lastSuccessAt < DUPLICATE_WINDOW_MS

    /** Returns a function that adds the new result to the state. */
    private fun readFor(screen: Screen, tag: Tag): (UiState) -> UiState {
        val startedAt = SystemClock.elapsedRealtime()
        when (screen) {
            Screen.Balance -> {
                val result = ReadResult(readBalance(tag), LocalDateTime.now())
                return { it.copy(result = result) }
            }
            Screen.CardData -> {
                val dump = readEverything(tag)
                val durationMs = SystemClock.elapsedRealtime() - startedAt
                val result = CardDataResult(dump, LocalDateTime.now(), durationMs, CardDataCsv.checksum(dump))
                return { it.copy(cardData = result) }
            }
        }
    }

    private fun readBalance(tag: Tag): CardReading = withCard(tag) { transport, systemCode ->
        TransitCardReader(transport).read(tag.id, systemCode)
    }

    private fun readEverything(tag: Tag): CardDump = withCard(tag) { transport, systemCode ->
        CardDumper(transport, TransitServices.KNOWN_OPEN).dump(tag.id, systemCode)
    }

    private fun <T> withCard(tag: Tag, block: (FelicaTransport, systemCode: Int) -> T): T {
        val nfcF = NfcF.get(tag) ?: throw TransitCardException(TransitReadFailure.NotTransitCard)
        return nfcF.use {
            it.connect()
            block(NfcFTransport(it), it.systemCode.toSystemCode())
        }
    }

    private fun Throwable.toReadError(): ReadError = when (this) {
        is TransitCardException -> when (failure) {
            TransitReadFailure.NotTransitCard -> ReadError.NotTransitCard
            TransitReadFailure.NoBalance -> ReadError.NoBalance
        }
        is TagLostException -> ReadError.CardRemoved
        // Android throws SecurityException ("tag is out of date") when the card left before we connected.
        is SecurityException -> ReadError.CardRemoved
        is IOException -> ReadError.Communication
        else -> ReadError.Communication
    }

    private fun ByteArray.toSystemCode(): Int =
        if (size == 2) ((this[0].toInt() and 0xFF) shl 8) or (this[1].toInt() and 0xFF) else 0xFFFF // "any system"

    private companion object {
        const val TAG = "BalanceViewModel"
        const val DUPLICATE_WINDOW_MS = 1500L
    }
}
