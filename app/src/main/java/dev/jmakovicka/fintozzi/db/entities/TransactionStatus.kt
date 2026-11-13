package dev.jmakovicka.fintozzi.db.entities

enum class TransactionStatus(val code: String) {
    RESTORED("RS"),
    PENDING("PN"),
    UNRECONCILED("UR"),
    CLEARED("CL"),
    RECONCILED("RC");

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: String): TransactionStatus {
            return byCode[code]
                ?: throw IllegalArgumentException("Unknown TransactionStatus code: '$code'")
        }
    }
}
