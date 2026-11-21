package dev.jmakovicka.fintozzi.db.entities

enum class AccountType(
    val hasIssuer: Boolean,
    val hasNumber: Boolean,
    val hasCreditLimit: Boolean,
) {
    CASH(hasIssuer = false, hasNumber = false, hasCreditLimit = false),
    BANK(hasIssuer = true, hasNumber = false, hasCreditLimit = false),
    DEBIT_CARD(hasIssuer = true, hasNumber = true, hasCreditLimit = false),
    CREDIT_CARD(hasIssuer = true, hasNumber = true, hasCreditLimit = true),
    ELECTRONIC(hasIssuer = true, hasNumber = false, hasCreditLimit = false),
    ASSET(hasIssuer = false, hasNumber = false, hasCreditLimit = false),
    LIABILITY(hasIssuer = false, hasNumber = false, hasCreditLimit = false),
    OTHER(hasIssuer = false, hasNumber = false, hasCreditLimit = false),
}
