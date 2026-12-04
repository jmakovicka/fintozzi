package dev.jmakovicka.fintozzi.data.notification.specialization

import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.notification.CapturedNotification
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Built-in [NotificationSpecialization] for Google Wallet and Google Pay payment notifications.
 */
@Singleton
class GoogleWalletSpecialization @Inject constructor() : NotificationSpecialization {

    override val id: String = ID

    override val sortOrder: Int = 10

    override val supportedPackages: Set<String> = SUPPORTED_PACKAGES

    override val supportsGroupSummary: Boolean = false

    override val titleRes: Int = R.string.notification_specialization_google_wallet_title

    override val summaryRes: Int = R.string.notification_specialization_google_wallet_summary

    override val createdNotificationTitleRes: Int =
        R.string.notification_specialization_google_wallet_created_title

    override fun parse(notification: CapturedNotification): SpecializedParsedTransaction? {
        val parsed = GoogleWalletNotificationParser.parse(
            title = notification.title,
            text = notification.text,
        ) ?: return null

        return SpecializedParsedTransaction(
            amount = parsed.amount,
            isIncome = false,
            currencyCode = parsed.currencyCode,
            accountHint = SpecializedAccountHint(
                cardLast4 = parsed.cardLast4,
                accountLabel = parsed.cardLabel,
                matchLabelAsTitleSubstring = true,
            ),
            payeeName = parsed.merchant,
            note = null,
        )
    }

    companion object {
        const val ID: String = "google_wallet"

        val SUPPORTED_PACKAGES: Set<String> = setOf(
            // Google Wallet
            "com.google.android.apps.walletnfcrel",
            // Google Pay (India)
            "com.google.android.apps.nbu.paisa.user",
        )
    }
}
