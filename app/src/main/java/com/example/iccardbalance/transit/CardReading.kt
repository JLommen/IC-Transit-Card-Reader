package com.example.iccardbalance.transit

import java.time.LocalDate

/** Everything read from one tap of a transit IC card. */
data class CardReading(
    /** Current balance in yen. */
    val balance: Int,
    /** Newest first. */
    val transactions: List<Transaction>,
) {
    companion object {
        /** Builds a reading from history records ordered newest first, as stored on the card. */
        fun fromHistory(records: List<HistoryRecord>): CardReading {
            require(records.isNotEmpty()) { "Need at least one history record" }
            val transactions = records.mapIndexed { i, record ->
                Transaction(
                    date = record.date,
                    kind = record.kind,
                    // Amounts are the change from the previous (older) balance; the oldest record has none.
                    amount = records.getOrNull(i + 1)?.let { older -> record.balance - older.balance },
                    balanceAfter = record.balance,
                )
            }
            return CardReading(balance = records.first().balance, transactions = transactions)
        }
    }
}

data class Transaction(
    val date: LocalDate?,
    val kind: TransactionKind,
    /** Signed change in yen (negative for payments), or null when it can't be known. */
    val amount: Int?,
    val balanceAfter: Int,
)
