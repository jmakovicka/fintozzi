package dev.jmakovicka.fintozzi.db.entities

enum class TransactionType(val code: Int) {
    REGULAR(0),
    TEMPLATE(1),
    SCHEDULED(2);

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: Int): TransactionType {
            return byCode[code]
                ?: throw IllegalArgumentException("Unknown TransactionType code: '$code'")
        }
    }
}
