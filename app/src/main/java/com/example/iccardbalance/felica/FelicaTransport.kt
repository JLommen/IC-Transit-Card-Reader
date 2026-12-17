package com.example.iccardbalance.felica

import java.io.IOException

/** Sends one FeliCa frame to a card and returns the card's response frame. */
fun interface FelicaTransport {
    @Throws(IOException::class)
    fun transceive(command: ByteArray): ByteArray
}
