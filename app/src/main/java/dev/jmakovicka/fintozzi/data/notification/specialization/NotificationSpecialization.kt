package dev.jmakovicka.fintozzi.data.notification.specialization

import androidx.annotation.StringRes
import dev.jmakovicka.fintozzi.data.notification.CapturedNotification
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hints used by [dev.jmakovicka.fintozzi.data.notification.NotificationTransactionProcessor]
 * to resolve a Fintozzi account from a specialized notification parser.
 */
data class SpecializedAccountHint(
    /** Last 4 digits of a card or account number, matched as a substring on `Account.number`. */
    val cardLast4: String? = null,
    /** Human-readable card or account label (e.g. `"Visa PrivatBank ••6810"` or `"Checking"`). */
    val accountLabel: String? = null,
    /**
     * When `true` and exact/number lookups do not match, falls back to finding an account whose
     * title (length >= 3) is contained inside [accountLabel] (case-insensitive).
     */
    val matchLabelAsTitleSubstring: Boolean = true,
)

/**
 * Structured transaction parsed by a [NotificationSpecialization] from an incoming notification.
 * Intentionally free of Android and Room dependencies so individual parsers can be unit-tested
 * on the JVM.
 */
data class SpecializedParsedTransaction(
    val amount: BigDecimal,
    val isIncome: Boolean = false,
    /** Explicit ISO 4217 3-letter currency code (e.g. `"EUR"`, `"UAH"`), or `null` for account currency. */
    val currencyCode: String? = null,
    val accountHint: SpecializedAccountHint = SpecializedAccountHint(),
    val toAccountHint: SpecializedAccountHint? = null,
    val payeeName: String? = null,
    val tagName: String? = null,
    /** Explicit transaction note, or `null` to apply the user's `saveBodyToNote` preference. */
    val note: String? = null,
    val timestampMillis: Long? = null,
)

/**
 * Built-in, app-specific notification parser (such as Google Wallet) that converts structured
 * notifications from specific Android packages into transactions without requiring user-authored
 * regex templates.
 *
 * To add a new specialization:
 * 1. Implement this interface.
 * 2. Bind the implementation via `@Binds @IntoSet` in
 *    [dev.jmakovicka.fintozzi.di.NotificationModule].
 *
 * Preferences, active-notification recognition, listener dispatch, template fallback, and
 * confirmation notifications pick up registered specializations automatically.
 */
interface NotificationSpecialization {
    /** Stable unique identifier used to persist per-specialization preferences (e.g. `"google_wallet"`). */
    val id: String

    /** Display and evaluation priority (lower runs first). */
    val sortOrder: Int get() = 0

    /** Android application package names handled by this specialization. */
    val supportedPackages: Set<String>

    /** Whether group summary notifications should be passed to [parse]. */
    val supportsGroupSummary: Boolean get() = false

    @get:StringRes
    val titleRes: Int

    @get:StringRes
    val summaryRes: Int

    /** Optional format string (`%1$s` = formatted amount) for the confirmation notification title. */
    @get:StringRes
    val createdNotificationTitleRes: Int? get() = null

    fun matchesPackage(packageName: String): Boolean = packageName in supportedPackages

    /**
     * Parses [notification] into a [SpecializedParsedTransaction], or returns `null` if the
     * notification is not a financial transaction (for example, a card-added or promotional alert).
     */
    fun parse(notification: CapturedNotification): SpecializedParsedTransaction?
}

/**
 * Registry of all Hilt-bound [NotificationSpecialization]s in deterministic evaluation order.
 */
@Singleton
class NotificationSpecializationRegistry @Inject constructor(
    specializations: Set<@JvmSuppressWildcards NotificationSpecialization>,
) {
    val all: List<NotificationSpecialization> = specializations.sortedWith(
        compareBy<NotificationSpecialization> { it.sortOrder }.thenBy { it.id },
    )

    fun byId(id: String): NotificationSpecialization? = all.firstOrNull { it.id == id }

    fun matchingPackage(packageName: String): List<NotificationSpecialization> =
        all.filter { it.matchesPackage(packageName) }
}
