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
