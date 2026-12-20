package com.example.iccardbalance.felica

import java.io.IOException

/** Everything a card reveals without a key. */
class CardDump(val systems: List<SystemDump>, val commandCount: Int)

/** One system: a separate "card within the card", with its own [idm]. */
class SystemDump(
    val code: Int,
    val idm: ByteArray,
    val pmm: ByteArray,
    val openServices: List<ServiceDump>,
    /** Services that exist but need the issuer's key. */
    val lockedServices: List<FelicaNode.Service>,
    /** False if the card would not list its contents, so there may be services we don't know about. */
    val isComplete: Boolean,
)

/** [blocks] is empty if the card refused to hand them over. */
class ServiceDump(val service: FelicaNode.Service, val blocks: List<ByteArray>)

/**
 * Reads every service on a card that needs no key, whatever kind of FeliCa card it is.
 *
 * This takes many more commands than reading a balance (one per service just to list them), so it is
 * kept separate from [com.example.iccardbalance.transit.TransitCardReader].
 *
 * Blocking: call from a background thread. Transport errors propagate as [IOException].
 *
 * @param knownServices services to try, by system code, on cards that don't support listing their contents
 */
class CardDumper(
    transport: FelicaTransport,
    private val knownServices: Map<Int, List<Int>> = emptyMap(),
) {
    private val client = FelicaClient(transport)

    /**
     * @param tagIdm the IDm Android reported when it discovered the card
     * @param tagSystemCode the system code Android reported with it
     */
    @Throws(IOException::class)
    fun dump(tagIdm: ByteArray, tagSystemCode: Int): CardDump {
        val systemCodes = try {
            client.requestSystemCodes(tagIdm).ifEmpty { listOf(tagSystemCode) }
        } catch (_: IOException) {
            // Simpler chips (FeliCa Lite) don't know this command. If the card is gone, polling fails next.
            listOf(tagSystemCode)
        }
        return CardDump(systemCodes.map(::dumpSystem), client.commandCount)
    }

    private fun dumpSystem(systemCode: Int): SystemDump {
        val polled = client.poll(systemCode)
        val listed = listServices(polled.idm)
        if (listed == null) client.poll(systemCode) // throws if the card has left, rather than being unable to list
        val services = listed ?: knownServices[systemCode].orEmpty().map(FelicaNode::Service)
        val (open, locked) = services.partition { it.isOpen }
        return SystemDump(
            code = systemCode,
            idm = polled.idm,
            pmm = polled.pmm,
            openServices = open.map { ServiceDump(it, client.readBlocks(polled.idm, it.code, MAX_BLOCKS)) },
            lockedServices = locked,
            isComplete = listed != null,
        )
    }

    /** Returns null if the card doesn't support listing its services. */
    private fun listServices(idm: ByteArray): List<FelicaNode.Service>? {
        val services = ArrayList<FelicaNode.Service>()
        for (index in 0 until MAX_NODES) {
            val node = try {
                client.searchServiceCode(idm, index)
            } catch (e: IOException) {
                if (index == 0) return null
                throw e
            }
            when (node) {
                null -> break
                is FelicaNode.Service -> services += node
                is FelicaNode.Area -> Unit // only groups services
            }
        }
        return services
    }

    private companion object {
        /** Limits of the 2-byte block list format, and a stop for cards that never end their list. */
        const val MAX_BLOCKS = 256
        const val MAX_NODES = 1024
    }
}
