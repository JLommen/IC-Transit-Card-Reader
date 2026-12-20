package com.example.iccardbalance.ui

import java.text.NumberFormat
import java.util.Locale

/** `¥1,234`, grouped for [locale]. */
fun formatYen(amount: Int, locale: Locale = Locale.getDefault()): String =
    "¥" + NumberFormat.getIntegerInstance(locale).format(amount)

/** `+¥3,000` or `−¥178` (true minus sign, so the sign is never mistaken for a dash). */
fun formatSignedYen(amount: Int, locale: Locale = Locale.getDefault()): String = when {
    amount > 0 -> "+" + formatYen(amount, locale)
    amount < 0 -> "\u2212" + formatYen(-amount, locale)
    else -> formatYen(0, locale)
}

/** `16 01 00 02` */
fun formatHex(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it) }

/** A system or service code as it is usually written: `090F`. */
fun formatCode(code: Int): String = "%04X".format(code)

/** A block to show, or a run of unused blocks to mention in one line. */
sealed interface BlockGroup {
    class Data(val index: Int, val bytes: ByteArray) : BlockGroup
    data class Zeros(val first: Int, val last: Int) : BlockGroup
}

fun groupBlocks(blocks: List<ByteArray>): List<BlockGroup> {
    val groups = ArrayList<BlockGroup>()
    blocks.forEachIndexed { i, block ->
        val previous = groups.lastOrNull()
        when {
            block.any { it != 0.toByte() } -> groups += BlockGroup.Data(i, block)
            previous is BlockGroup.Zeros -> groups[groups.lastIndex] = previous.copy(last = i)
            else -> groups += BlockGroup.Zeros(i, i)
        }
    }
    return groups
}
