package com.example.iccardbalance.felica

import java.io.IOException

/** The card answered, but not with a well-formed response to what we sent. */
open class FelicaProtocolException(message: String) : IOException(message)

/** The card rejected a command and reported FeliCa status flags. */
class FelicaStatusException(val status1: Int, val status2: Int) :
    FelicaProtocolException("Card returned status %02X %02X".format(status1, status2))
