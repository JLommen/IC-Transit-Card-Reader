package com.example.iccardbalance.transit

/** Services in the shared transit system that can be read without a key. Names are community-documented. */
object TransitServices {
    const val ATTRIBUTES = 0x008B
    const val GATE_LOG = 0x108F
    const val SF_ENTRY = 0x10CB

    /** What to try on a card that won't list its own services, by system code. */
    val KNOWN_OPEN: Map<Int, List<Int>> = mapOf(
        TransitCardReader.SYSTEM_CODE_TRANSIT to
            listOf(ATTRIBUTES, TransitCardReader.SERVICE_HISTORY, GATE_LOG, SF_ENTRY),
    )
}
