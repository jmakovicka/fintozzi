package dev.jmakovicka.fintozzi.db.entities

enum class AttributeType(val code: Int) {
    TEXT(1),
    NUMBER(2),
    LIST(3),
    CHECKBOX(4);

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: Int): AttributeType {
            return byCode[code]
                ?: throw IllegalArgumentException("Unknown AttributeType code: '$code'")
        }
    }
}
