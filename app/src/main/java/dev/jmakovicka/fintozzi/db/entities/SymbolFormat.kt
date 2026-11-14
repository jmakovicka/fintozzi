package dev.jmakovicka.fintozzi.db.entities

enum class SymbolFormat(val code: String) {
    RIGHT_SPACE("RS"),
    RIGHT("R"),
    LEFT_SPACE("LS"),
    LEFT("L");

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun fromCode(code: String): SymbolFormat {
            return byCode[code]
                ?: throw IllegalArgumentException("Unknown SymbolFormat code: '$code'")
        }
    }
}
