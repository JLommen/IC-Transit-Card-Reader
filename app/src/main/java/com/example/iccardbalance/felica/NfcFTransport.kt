package com.example.iccardbalance.felica

import android.nfc.tech.NfcF

/** [FelicaTransport] backed by Android's NFC-F tag technology. The caller connects and closes [nfcF]. */
class NfcFTransport(private val nfcF: NfcF) : FelicaTransport {
    override fun transceive(command: ByteArray): ByteArray = nfcF.transceive(command)
}
