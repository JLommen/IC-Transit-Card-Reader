package com.example.iccardbalance

import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.NfcF
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import com.example.iccardbalance.felica.NfcFTransport
import com.example.iccardbalance.transit.CardReading
import com.example.iccardbalance.transit.TransitCardException
import com.example.iccardbalance.transit.TransitCardReader
import com.example.iccardbalance.transit.TransitReadFailure
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean

enum class NfcAvailability { Ready, Disabled, Unavailable }

enum class ReadError { CardRemoved, NotTransitCard, NoBalance, Communication }

sealed interface ReadStatus {
    data object Idle : ReadStatus
    data object Reading : ReadStatus
    data class Failed(val error: ReadError) : ReadStatus
}

data class ReadResult(val reading: CardReading, val readAt: LocalDateTime)

data class UiState(
    val nfc: NfcAvailability = NfcAvailability.Ready,
    val status: ReadStatus = ReadStatus.Idle,
    /** The last successful read. Kept when a later read fails (docs/user-experience.md, principle 3). */
    val result: ReadResult? = null,
)

/** One-off signals for the UI, such as haptics. */
enum class ReadFeedback { Success, Failure }

class BalanceViewModel : ViewModel() {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _feedback = Channel<ReadFeedback>(Channel.BUFFERED)
    val feedback: Flow<ReadFeedback> = _feedback.receiveAsFlow()

    private val reading = AtomicBoolean(false)

    @Volatile private var lastSuccessId: ByteArray? = null
    @Volatile private var lastSuccessAt = 0L

    fun setNfcAvailability(availability: NfcAvailability) {
        _state.update { it.copy(nfc = availability) }
    }

    /**
     * Reads [tag] and publishes the outcome. Blocks while talking to the card, so call it from
     * a background thread (the NFC reader callback already runs on one).
     */
    fun readTag(tag: Tag) {
        if (!reading.compareAndSet(false, true)) return // one read at a time
        try {
            if (isRepeatOfLastSuccess(tag)) return
            _state.update { it.copy(status = ReadStatus.Reading) }
            val outcome = runCatching { readCard(tag) }
            outcome.onSuccess { card ->
                lastSuccessId = tag.id
                lastSuccessAt = SystemClock.elapsedRealtime()
                _state.update { it.copy(status = ReadStatus.Idle, result = ReadResult(card, LocalDateTime.now())) }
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

    private fun readCard(tag: Tag): CardReading {
        val nfcF = NfcF.get(tag) ?: throw TransitCardException(TransitReadFailure.NotTransitCard)
        return nfcF.use {
            it.connect()
            TransitCardReader(NfcFTransport(it)).read(tag.id, it.systemCode.toSystemCode())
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
        if (size == 2) ((this[0].toInt() and 0xFF) shl 8) or (this[1].toInt() and 0xFF) else -1

    private companion object {
        const val TAG = "BalanceViewModel"
        const val DUPLICATE_WINDOW_MS = 1500L
    }
}
