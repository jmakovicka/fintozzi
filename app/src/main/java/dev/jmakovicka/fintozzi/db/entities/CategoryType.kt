package dev.jmakovicka.fintozzi.db.entities

enum class CategoryType(val code: Int) {
    EXPENSE(0),
    INCOME(1);

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: Int): CategoryType {
            return byCode[code]
                ?: throw IllegalArgumentException("Unknown CategoryType code: '$code'")
        }
    }
}
