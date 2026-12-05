package dev.jmakovicka.fintozzi.data.backup

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream
import kotlin.time.Instant

class BackupCodecAndParserTest {

    private val parser = BackupParser(timeZone = TimeZone.UTC)
    private val serializer = BackupSerializer()

    @Test
    fun `detects Financisto vs Fintozzi format from package header`() {
        assertEquals(
            BackupFormat.FINANCISTO,
            BackupHeader(packageName = "ru.orangesoftware.financisto").detectFormat(),
        )
        assertEquals(
            BackupFormat.FINANCISTO,
            BackupHeader(packageName = "ru.dsolonenko.financisto").detectFormat(),
        )
        assertEquals(
            BackupFormat.FINANCISTO,
            BackupHeader(packageName = "cz.jmakovicka.financisto").detectFormat(),
        )
        assertEquals(
            BackupFormat.FINTOZZI,
            BackupHeader(packageName = "dev.jmakovicka.fintozzi").detectFormat(),
        )
        assertEquals(
            BackupFormat.FINTOZZI,
            BackupHeader(packageName = "dev.jmakovicka.fintozzi.debug").detectFormat(),
        )
        assertEquals(
            BackupFormat.FINTOZZI,
            BackupHeader(packageName = "cz.jmakovicka.fintozzi").detectFormat(),
        )
    }

    @Test
    fun `parses gzipped legacy Financisto backup with all compatibility conversions`() {
        val legacyBackupText = """
            PACKAGE:cz.jmakovicka.financisto
            VERSION_CODE:16
            VERSION_NAME:2.0.4
            DATABASE_VERSION:217
            #START
            ${"$"}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            decimals:2
            decimal_separator:'.'
            group_separator:','
            symbol_format:RS
            updated_on:0
            ${"$$"}
            ${"$"}ENTITY:currency
            _id:2
            name:USD
            title:US Dollar
            symbol:${"$"}
            is_default:0
            decimals:2
            symbol_format:L
            ${"$$"}
            ${"$"}ENTITY:locations
            _id:0
            name:Current location
            ${"$$"}
            ${"$"}ENTITY:locations
            _id:10
            name:Downtown Market
            is_payee:0
            latitude:50.08
            longitude:14.42
            ${"$$"}
            ${"$"}ENTITY:project
            _id:0
            title:No project
            ${"$$"}
            ${"$"}ENTITY:project
            _id:20
            title:Home Renovation
            is_active:1
            ${"$$"}
            ${"$"}ENTITY:project
            _id:21
            title:Trip
            is_active:1
            ${"$$"}
            ${"$"}ENTITY:category
            _id:-1
            title:Split
            left:0
            right:0
            ${"$$"}
            ${"$"}ENTITY:category
            _id:1
            title:Food
            left:1
            right:6
            type:0
            last_location_id:0
            last_project_id:0
            ${"$$"}
            ${"$"}ENTITY:category
            _id:2
            title:Groceries
            left:2
            right:3
            type:0
            last_location_id:10
            last_project_id:20
            ${"$$"}
            ${"$"}ENTITY:category
            _id:3
            title:Dining
            left:4
            right:5
            type:0
            ${"$$"}
            ${"$"}ENTITY:category
            _id:4
            title:Salary
            left:7
            right:8
            type:1
            ${"$$"}
            ${"$"}ENTITY:payee
            _id:30
            title:Local Bakery
            last_category_id:2
            ${"$$"}
            ${"$"}ENTITY:payee
            _id:31
            title:Dangling Payee
            last_category_id:999
            ${"$$"}
            ${"$"}ENTITY:account
            _id:100
            title:My Visa
            creation_date:1700000000000
            currency_id:1
            total_amount:50000
            type:VISA
            is_active:1
            is_include_into_totals:1
            last_category_id:0
            last_transaction_date:0
            updated_on:1700000100000
            ${"$$"}
            ${"$"}ENTITY:account
            _id:101
            title:Online Wallet
            creation_date:1700000000000
            currency_id:2
            type:PAYPAL
            ${"$$"}
            ${"$"}ENTITY:attributes
            _id:40
            name:Warranty Months
            type:2
            default_value:24
            ${"$$"}
            ${"$"}ENTITY:category_attribute
            category_id:2
            attribute_id:40
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:1001
            from_account_id:100
            to_account_id:0
            category_id:-1
            project_id:0
            location_id:10
            payee_id:30
            from_amount:-5000
            datetime:1704067200000
            is_template:1
            template_name:Weekly Shop
            status:CL
            provider:gps
            accuracy:10.5
            latitude:50.08
            longitude:14.42
            attached_picture:legacy.jpg
            is_ccard_payment:0
            remote_key:flowzr_1
            blob_key:blob_1
            parent_id:0
            original_currency_id:0
            updated_on:1704067205000
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:1002
            from_account_id:100
            category_id:2
            project_id:20
            from_amount:-3000
            datetime:1704067200000
            is_template:0
            parent_id:1001
            status:UR
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:1003
            from_account_id:100
            category_id:3
            from_amount:-2000
            datetime:1704067200000
            is_template:0
            parent_id:1001
            status:UR
            ${"$$"}
            ${"$"}ENTITY:transaction_attribute
            transaction_id:1001
            attribute_id:-1
            value:delete_after_expired
            ${"$$"}
            ${"$"}ENTITY:transaction_attribute
            transaction_id:1001
            attribute_id:40
            value:12
            ${"$$"}
            ${"$"}ENTITY:currency_exchange_rate
            from_currency_id:1
            to_currency_id:2
            rate_date:1704067200000
            rate:1.105
            ${"$$"}
            ${"$"}ENTITY:budget
            _id:500
            title:Monthly Food
            currency_id:0
            budget_account_id:100
            category_id:2,3,999
            project_id:20,21
            amount:40000
            include_subcategories:1
            parent_budget_id:0
            ${"$$"}
            ${"$"}ENTITY:budget
            _id:501
            title:Monthly Food Jan
            currency_id:0
            budget_account_id:100
            amount:40000
            parent_budget_id:500
            ${"$$"}
            ${"$"}ENTITY:sms_template
            _id:1
            title:Ignored SMS
            ${"$$"}
            ${"$"}ENTITY:ccard_closing_date
            account_id:100
            period:202401
            closing_day:15
            ${"$$"}
            #END
        """.trimIndent()

        val gzipped = gzip(legacyBackupText)
        val parsed = parser.parse(ByteArrayInputStream(gzipped))

        assertEquals(BackupFormat.FINANCISTO, parsed.format)
        assertEquals("cz.jmakovicka.financisto", parsed.header.packageName)
        assertEquals(217, parsed.header.databaseVersion)

        val snapshot = parsed.snapshot
        assertEquals(2, snapshot.currencies.size)
        assertEquals("'.'", snapshot.currencies[0].decimalSeparator)
        assertNull(snapshot.currencies[0].updateDatetime)

        // Legacy locations are discarded; system id=0 project excluded; remaining projects converted to Tags
        assertEquals(2, snapshot.tags.size)
        assertEquals(
            mapOf(TagId(20) to "Home Renovation", TagId(21) to "Trip"),
            snapshot.tags.associate { it.id to it.title },
        )

        // Nested-set categories converted to adjacency list with sibling sortOrder
        val categoriesById = snapshot.categories.associateBy { it.id }
        assertEquals(4, categoriesById.size)
        assertNull(categoriesById[CategoryId(1)]?.parentId)
        assertEquals(0, categoriesById[CategoryId(1)]?.sortOrder)
        assertEquals(1L, categoriesById[CategoryId(2)]?.parentId?.value)
        assertEquals(0, categoriesById[CategoryId(2)]?.sortOrder)
        assertEquals(1L, categoriesById[CategoryId(3)]?.parentId?.value)
        assertEquals(1, categoriesById[CategoryId(3)]?.sortOrder)
        assertNull(categoriesById[CategoryId(4)]?.parentId)
        assertEquals(1, categoriesById[CategoryId(4)]?.sortOrder)
        assertEquals(CategoryType.INCOME, categoriesById[CategoryId(4)]?.type)

        // Payees imported with legacy last_category_id discarded
        val payeesById = snapshot.payees.associateBy { it.id }
        assertEquals("Local Bakery", payeesById[PayeeId(30)]?.title)
        assertEquals("Dangling Payee", payeesById[PayeeId(31)]?.title)

        // Account legacy type normalization
        val accountsById = snapshot.accounts.associateBy { it.id }
        val visaAccount = accountsById[AccountId(100)]!!
        assertEquals(AccountType.DEBIT_CARD, visaAccount.type)
        assertNull(visaAccount.lastTransactionDatetime)
        assertEquals(Instant.fromEpochMilliseconds(1700000100000), visaAccount.updateDatetime)

        val paypalAccount = accountsById[AccountId(101)]!!
        assertEquals(AccountType.ELECTRONIC, paypalAccount.type)

        // Attribute renamed name -> title, int code -> AttributeType
        assertEquals(1, snapshot.attributes.size)
        assertEquals("Warranty Months", snapshot.attributes[0].title)
        assertEquals(AttributeType.NUMBER, snapshot.attributes[0].type)

        // Transactions: parent split flag + template type propagation to split children
        assertEquals(3, snapshot.transactions.size)
        val parentTx = snapshot.transactions[0]
        assertEquals(TransactionId(1001), parentTx.id)
        assertTrue(parentTx.isSplitParent)
        assertNull(parentTx.categoryId)
        assertNull(parentTx.toAccountId)
        assertNull(parentTx.originalCurrencyId)
        assertEquals(TransactionType.TEMPLATE, parentTx.type)
        assertEquals(TransactionStatus.CLEARED, parentTx.status)

        val child1 = snapshot.transactions[1]
        val child2 = snapshot.transactions[2]
        assertEquals(1001L, child1.parentId?.value)
        assertEquals(TransactionType.TEMPLATE, child1.type)
        assertEquals(TransactionType.TEMPLATE, child2.type)

        // Legacy transaction project_id=20 converted to TransactionTag; project_id=0 skipped
        assertEquals(
            listOf(TransactionTag(TransactionId(1002), TagId(20))),
            snapshot.transactionTags,
        )

        // TransactionAttribute skipped system attribute -1
        assertEquals(
            listOf(TransactionAttribute(TransactionId(1001), AttributeId(40), "12")),
            snapshot.transactionAttributes,
        )

        // Exchange rate date converted from epoch ms (2024-01-01T00:00:00Z)
        assertEquals(1, snapshot.exchangeRates.size)
        assertEquals(LocalDate(2024, 1, 1), snapshot.exchangeRates[0].rateDate)
        assertEquals(1.105, snapshot.exchangeRates[0].rate, 1e-6)

        // Budgets: nullable currencyId, parent before child, split CSV into join tables
        assertEquals(listOf(BudgetId(500), BudgetId(501)), snapshot.budgets.map { it.id })
        assertNull(snapshot.budgets[0].currencyId)
        assertEquals(100L, snapshot.budgets[0].budgetAccountId?.value)
        assertEquals(
            listOf(
                BudgetCategory(BudgetId(500), CategoryId(2)),
                BudgetCategory(BudgetId(500), CategoryId(3)),
            ),
            snapshot.budgetCategories,
        )
        assertEquals(
            listOf(
                BudgetTag(BudgetId(500), TagId(20)),
                BudgetTag(BudgetId(500), TagId(21)),
            ),
            snapshot.budgetTags,
        )
    }

    @Test
    fun `round-trips native Fintozzi backup format losslessly with snake_case fields`() {
        val original = BackupSnapshot(
            currencies = listOf(
                Currency(
                    id = CurrencyId(1),
                    name = "EUR",
                    title = "Euro",
                    symbol = "€",
                    isDefault = true,
                    decimals = 2,
                    decimalSeparator = ".",
                    groupSeparator = " ",
                    symbolFormat = SymbolFormat.RIGHT_SPACE,
                    updateDatetime = Instant.fromEpochMilliseconds(1_700_000_000_000),
                ),
            ),
            tags = listOf(
                Tag(id = TagId(1), title = "Everyday", color = 0xFF43A047.toInt()),
                Tag(id = TagId(2), title = "Work"),
            ),
            categories = listOf(
                Category(id = CategoryId(1), title = "Food", parentId = null, sortOrder = 0),
                Category(
                    id = CategoryId(2),
                    title = "Coffee",
                    parentId = CategoryId(1),
                    sortOrder = 0,
                    type = CategoryType.EXPENSE,
                ),
            ),
            payees = listOf(
                Payee(id = PayeeId(1), title = "Roastery"),
            ),
            accounts = listOf(
                Account(
                    id = AccountId(1),
                    title = "Pocket Cash",
                    creationDatetime = Instant.fromEpochMilliseconds(1_700_000_000_000),
                    currencyId = CurrencyId(1),
                    totalAmount = Amount(-450),
                    type = AccountType.CASH,
                    lastTransactionDatetime = Instant.fromEpochMilliseconds(1_700_000_500_000),
                ),
            ),
            attributes = listOf(
                Attribute(
                    id = AttributeId(1),
                    type = AttributeType.CHECKBOX,
                    title = "Reimbursable",
                    defaultValue = "0",
                ),
            ),
            categoryAttributes = listOf(
                CategoryAttribute(CategoryId(2), AttributeId(1)),
            ),
            transactions = listOf(
                Transaction(
                    id = TransactionId(1),
                    fromAccountId = AccountId(1),
                    categoryId = CategoryId(2),
                    payeeId = PayeeId(1),
                    note = "Line one\nLine two",
                    fromAmount = Amount(-450),
                    datetime = Instant.fromEpochMilliseconds(1_700_000_500_000),
                    type = TransactionType.REGULAR,
                    isSplitParent = false,
                    status = TransactionStatus.RECONCILED,
                ),
            ),
            transactionAttributes = listOf(
                TransactionAttribute(TransactionId(1), AttributeId(1), "1"),
            ),
            transactionTags = listOf(
                TransactionTag(TransactionId(1), TagId(1)),
                TransactionTag(TransactionId(1), TagId(2)),
            ),
            exchangeRates = listOf(
                CurrencyExchangeRate(
                    fromCurrencyId = CurrencyId(1),
                    toCurrencyId = CurrencyId(1),
                    rateDate = LocalDate(2025, 3, 15),
                    rate = 1.0,
                ),
            ),
            budgets = listOf(
                Budget(
                    id = BudgetId(1),
                    title = "Coffee Budget",
                    currencyId = null,
                    budgetAccountId = AccountId(1),
                    amount = Amount(5000),
                    startDate = Instant.fromEpochMilliseconds(1_700_000_000_000),
                    endDate = Instant.fromEpochMilliseconds(1_702_592_000_000),
                ),
            ),
            budgetCategories = listOf(
                BudgetCategory(BudgetId(1), CategoryId(2)),
            ),
            budgetTags = listOf(
                BudgetTag(BudgetId(1), TagId(1)),
                BudgetTag(BudgetId(1), TagId(2)),
            ),
        )

        val header = BackupHeader(
            packageName = "dev.jmakovicka.fintozzi",
            versionCode = 1,
            versionName = "1.0",
            databaseVersion = 1,
        )

        // Plain-text check for snake_case keys
        val plainBytes = ByteArrayOutputStream()
        serializer.write(plainBytes, original, header, useGzip = false)
        val plainText = plainBytes.toString(StandardCharsets.UTF_8.name())
        assertTrue(plainText.contains("PACKAGE:dev.jmakovicka.fintozzi"))
        assertTrue(plainText.contains("ESCAPED_NEWLINES:1"))
        assertTrue(plainText.contains("\$ENTITY:tag"))
        assertTrue(plainText.contains("\$ENTITY:transaction"))
        assertTrue(plainText.contains("\$ENTITY:transaction_tag"))
        assertTrue(plainText.contains("creation_datetime:"))
        assertTrue(plainText.contains("is_split_parent:0"))
        assertTrue(plainText.contains("note:Line one\\nLine two"))
        assertTrue(plainText.contains("rate_date:2025-03-15"))
        assertTrue(plainText.contains("\$ENTITY:budget_category"))
        assertTrue(plainText.contains("\$ENTITY:budget_tag"))
        assertFalse(plainText.contains("\$ENTITY:location"))
        assertFalse(plainText.contains("location_id:"))

        // GZIP round-trip preserves multiline note and tags losslessly
        val gzipBytes = ByteArrayOutputStream()
        serializer.write(gzipBytes, original, header, useGzip = true)
        val parsed = parser.parse(ByteArrayInputStream(gzipBytes.toByteArray()))

        assertEquals(BackupFormat.FINTOZZI, parsed.format)
        assertEquals(header, parsed.header)
        assertEquals(original, parsed.snapshot)
        assertFalse(parsed.snapshot.transactions.single().isSplitParent)
    }

    @Test
    fun `merges hybrid backup with both tags and legacy projects without ID collisions or duplicates`() {
        val hybridBackup = """
            PACKAGE:ru.orangesoftware.financisto
            VERSION_CODE:100
            VERSION_NAME:1.0
            DATABASE_VERSION:220
            #START
            ${"$"}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            ${"$$"}
            ${"$"}ENTITY:account
            _id:1
            title:Wallet
            creation_date:1700000000000
            currency_id:1
            ${"$$"}
            ${"$"}ENTITY:tag
            _id:1
            title:Vacation
            color:-16540699
            ${"$$"}
            ${"$"}ENTITY:project
            _id:1
            title:Renovation
            ${"$$"}
            ${"$"}ENTITY:project
            _id:2
            title:vacation
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:10
            from_account_id:1
            from_amount:-5000
            datetime:1704067200000
            project_id:1
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:11
            from_account_id:1
            from_amount:-2500
            datetime:1704067200000
            project_id:2
            ${"$$"}
            ${"$"}ENTITY:transaction_tag
            transaction_id:10
            tag_id:1
            ${"$$"}
            ${"$"}ENTITY:budget
            _id:50
            title:Combined
            budget_currency_id:1
            amount:10000
            project_id:1,2
            ${"$$"}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(hybridBackup.toByteArray(StandardCharsets.UTF_8)))
        val snapshot = parsed.snapshot

        // Project 2 ("vacation") merged into existing Tag 1 ("Vacation"); Project 1 ("Renovation") remapped to Tag 2
        assertEquals(2, snapshot.tags.size)
        val vacation = snapshot.tags.single { it.title == "Vacation" }
        val renovation = snapshot.tags.single { it.title == "Renovation" }
        assertEquals(TagId(1), vacation.id)
        assertEquals(-16540699, vacation.color)
        assertEquals(TagId(2), renovation.id)

        // Transaction 10 has both native tag 1 (Vacation) and converted project 1 -> tag 2 (Renovation)
        // Transaction 11's project 2 ("vacation") deduplicated onto tag 1 (Vacation)
        assertEquals(
            setOf(
                TransactionTag(TransactionId(10), TagId(1)),
                TransactionTag(TransactionId(10), TagId(2)),
                TransactionTag(TransactionId(11), TagId(1)),
            ),
            snapshot.transactionTags.toSet(),
        )
        assertEquals(
            setOf(
                BudgetTag(BudgetId(50), TagId(1)),
                BudgetTag(BudgetId(50), TagId(2)),
            ),
            snapshot.budgetTags.toSet(),
        )
    }

    @Test
    fun `normalizes split parent flag based on actual split children`() {
        val backupText = """
            PACKAGE:ru.orangesoftware.financisto
            VERSION_CODE:105
            VERSION_NAME:1.6.11
            DATABASE_VERSION:217
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:CZK
            title:Czech Koruna
            symbol:Kč
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:10
            title:Bank
            currency_id:1
            type:BANK
            creation_date:1600000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:100
            from_account_id:10
            category_id:-1
            from_amount:-214380
            datetime:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:200
            from_account_id:10
            category_id:0
            from_amount:-1000
            datetime:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:201
            parent_id:200
            from_account_id:10
            category_id:-1
            from_amount:-1000
            datetime:1312149600000
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(backupText.toByteArray(StandardCharsets.UTF_8)))
        val txById = parsed.snapshot.transactions.associateBy { it.id }

        val childlessSplit = txById[TransactionId(100)]!!
        assertFalse(childlessSplit.isSplitParent)
        assertNull(childlessSplit.categoryId)

        val parentWithChild = txById[TransactionId(200)]!!
        assertTrue(parentWithChild.isSplitParent)

        val childTx = txById[TransactionId(201)]!!
        assertFalse(childTx.isSplitParent)
        assertEquals(200L, childTx.parentId?.value)
    }

    @Test
    fun `preserves transfer-in split children from legacy holo backups while dropping unrelated splits`() {
        val backupText = """
            PACKAGE:ru.orangesoftware.financisto
            VERSION_CODE:105
            VERSION_NAME:1.6.11
            DATABASE_VERSION:217
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Checking
            currency_id:1
            type:BANK
            creation_date:1600000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:2
            title:Savings
            currency_id:1
            type:BANK
            creation_date:1600000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:3
            title:Cash
            currency_id:1
            type:CASH
            creation_date:1600000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:10
            from_account_id:1
            category_id:-1
            from_amount:1500
            datetime:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:11
            parent_id:10
            from_account_id:1
            from_amount:1000
            datetime:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:12
            parent_id:10
            from_account_id:2
            to_account_id:1
            from_amount:-500
            to_amount:500
            datetime:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:13
            parent_id:10
            from_account_id:2
            to_account_id:3
            from_amount:-100
            to_amount:100
            datetime:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:14
            parent_id:10
            from_account_id:2
            from_amount:-100
            datetime:1700000000000
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(backupText.toByteArray(StandardCharsets.UTF_8)))
        val txById = parsed.snapshot.transactions.associateBy { it.id }

        assertTrue(txById[TransactionId(10)]!!.isSplitParent)
        assertTrue(TransactionId(11) in txById)
        val transferIn = txById[TransactionId(12)]!!
        assertEquals(AccountId(2), transferIn.fromAccountId)
        assertEquals(AccountId(1), transferIn.toAccountId)
        assertEquals(Amount(-500), transferIn.fromAmount)
        assertEquals(Amount(500), transferIn.toAmount)
        assertEquals(TransactionId(10), transferIn.parentId)
        assertNull(txById[TransactionId(13)])
        assertNull(txById[TransactionId(14)])
    }

    @Test
    fun `discards legacy Fintozzi location entities and location references on import`() {
        val backupText = """
            PACKAGE:dev.jmakovicka.fintozzi
            VERSION_CODE:1
            VERSION_NAME:1.0
            DATABASE_VERSION:1
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:location
            _id:5
            name:Downtown
            title:Downtown
            ${'$'}${'$'}
            ${'$'}ENTITY:category
            _id:2
            title:Coffee
            last_location_id:5
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Wallet
            currency_id:1
            type:CASH
            creation_datetime:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:transaction
            _id:10
            from_account_id:1
            category_id:2
            location_id:5
            from_amount:-450
            datetime:1700000500000
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(backupText.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(BackupFormat.FINTOZZI, parsed.format)
        assertEquals(1, parsed.snapshot.categories.size)
        assertEquals(1, parsed.snapshot.transactions.size)
        assertEquals(TransactionId(10), parsed.snapshot.transactions.single().id)
    }

    @Test
    fun `escapes and unescapes newlines and backslashes while preserving legacy literal backslashes`() {
        val raw = "First\nSecond\r\nLiteral \\n and \\\\ slash"
        val escaped = BackupStreamCodec.escapeValue(raw)
        assertFalse('\n' in escaped)
        assertFalse('\r' in escaped)
        assertEquals(raw, BackupStreamCodec.unescapeValue(escaped))

        // Legacy backup without ESCAPED_NEWLINES header preserves literal backslashes untouched
        val legacyBackup = """
            PACKAGE:ru.orangesoftware.financisto
            VERSION_CODE:105
            VERSION_NAME:1.6.11
            DATABASE_VERSION:217
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Wallet
            currency_id:1
            type:CASH
            creation_date:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:10
            from_account_id:1
            from_amount:-500
            datetime:1312149600000
            note:C:\new\receipt.txt
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val legacyParsed = parser.parse(ByteArrayInputStream(legacyBackup.toByteArray(StandardCharsets.UTF_8)))
        assertFalse(legacyParsed.header.escapedNewlines)
        assertEquals("C:\\new\\receipt.txt", legacyParsed.snapshot.transactions.single().note)

        // financisto1-holo backup with backup_newlines enabled can be parsed with unescapeNewlines = true
        val holoEscapedBackup = """
            PACKAGE:tw.tib.financisto
            VERSION_CODE:272
            VERSION_NAME:2.72
            DATABASE_VERSION:225
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Wallet
            currency_id:1
            type:CASH
            creation_date:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:10
            from_account_id:1
            from_amount:-500
            datetime:1312149600000
            note:Line 1\nLine 2\\path
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val holoParsed = parser.parse(
            inputStream = ByteArrayInputStream(holoEscapedBackup.toByteArray(StandardCharsets.UTF_8)),
            unescapeNewlines = true,
        )
        assertEquals("Line 1\nLine 2\\path", holoParsed.snapshot.transactions.single().note)
    }

    @Test
    fun `legacy restore rescales amounts from max(2, decimals) to clamped storage scale while native backups are unchanged`() {
        // Legacy backup with:
        // - JPY (decimals=0): stored at scale max(2,0)=2 -> rescaled 2 -> 0
        // - KWD (decimals=3): stored at scale max(2,3)=3 -> stays 3
        // - BTC (decimals=4): stored at scale max(2,4)=4 -> clamped to 3, rescaled 4 -> 3
        val legacyBackup = """
            PACKAGE:tw.tib.financisto
            VERSION_CODE:272
            VERSION_NAME:2.72
            DATABASE_VERSION:225
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:JPY
            title:Japanese Yen
            symbol:¥
            decimals:0
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:currency
            _id:2
            name:KWD
            title:Kuwaiti Dinar
            symbol:KD
            decimals:3
            ${'$'}${'$'}
            ${'$'}ENTITY:currency
            _id:3
            name:BTC
            title:Bitcoin
            symbol:₿
            decimals:4
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Yen Card
            currency_id:1
            type:CREDIT_CARD
            total_amount:-100000
            total_limit:5000000
            creation_date:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:2
            title:Dinar Cash
            currency_id:2
            type:CASH
            total_amount:1234
            creation_date:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:3
            title:Crypto
            currency_id:3
            type:ASSET
            total_amount:12345
            creation_date:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:10
            from_account_id:1
            from_amount:-100000
            datetime:1312149600000
            category_id:-1
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:11
            parent_id:10
            from_account_id:1
            from_amount:-33340
            datetime:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:12
            parent_id:10
            from_account_id:1
            from_amount:-33330
            datetime:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:13
            parent_id:10
            from_account_id:1
            from_amount:-33330
            datetime:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:20
            from_account_id:2
            from_amount:1234
            datetime:1312149601000
            ${'$'}${'$'}
            ${'$'}ENTITY:transactions
            _id:30
            from_account_id:3
            from_amount:12345
            datetime:1312149602000
            ${'$'}${'$'}
            ${'$'}ENTITY:budget
            _id:1
            title:Yen Budget
            budget_currency_id:1
            amount:2500000
            ${'$'}${'$'}
            ${'$'}ENTITY:budget
            _id:2
            title:Dinar Budget
            budget_currency_id:2
            amount:500000
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val legacyParsed = parser.parse(ByteArrayInputStream(legacyBackup.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(BackupFormat.FINANCISTO, legacyParsed.format)

        val currenciesById = legacyParsed.snapshot.currencies.associateBy { it.id }
        assertEquals(0, currenciesById.getValue(CurrencyId(1)).decimals)
        assertEquals(3, currenciesById.getValue(CurrencyId(2)).decimals)
        assertEquals(3, currenciesById.getValue(CurrencyId(3)).decimals)

        val accountsById = legacyParsed.snapshot.accounts.associateBy { it.id }
        assertEquals(Amount(-1_000L), accountsById.getValue(AccountId(1)).totalAmount)
        assertEquals(Amount(50_000L), accountsById.getValue(AccountId(1)).totalLimit)
        assertEquals(Amount(1_234L), accountsById.getValue(AccountId(2)).totalAmount)
        assertEquals(Amount(1_235L), accountsById.getValue(AccountId(3)).totalAmount)

        val txById = legacyParsed.snapshot.transactions.associateBy { it.id }
        // JPY split: -1000.00 -> -1000; children -333.40 -> -333, -333.30 -> -333, -333.30 -> -333 adjusted to -334
        assertEquals(Amount(-1_000L), txById.getValue(TransactionId(10)).fromAmount)
        assertEquals(Amount(-333L), txById.getValue(TransactionId(11)).fromAmount)
        assertEquals(Amount(-333L), txById.getValue(TransactionId(12)).fromAmount)
        assertEquals(Amount(-334L), txById.getValue(TransactionId(13)).fromAmount)
        // KWD untouched at scale 3; BTC rescaled 4 -> 3 (HALF_UP)
        assertEquals(Amount(1_234L), txById.getValue(TransactionId(20)).fromAmount)
        assertEquals(Amount(1_235L), txById.getValue(TransactionId(30)).fromAmount)

        val budgetsById = legacyParsed.snapshot.budgets.associateBy { it.id }
        assertEquals(Amount(25_000L), budgetsById.getValue(BudgetId(1)).amount)
        assertEquals(Amount(500_000L), budgetsById.getValue(BudgetId(2)).amount)

        // Native Fintozzi backup with JPY (decimals=0) and KWD (decimals=3) is NOT rescaled
        val nativeBackup = """
            PACKAGE:dev.jmakovicka.fintozzi
            FORMAT:fintozzi
            FORMAT_VERSION:1
            ESCAPED_NEWLINES:1
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:JPY
            title:Japanese Yen
            symbol:¥
            decimals:0
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Yen Cash
            currency_id:1
            type:CASH
            total_amount:1500
            total_limit:50000
            creation_datetime:1312149600000
            ${'$'}${'$'}
            ${'$'}ENTITY:transaction
            _id:10
            from_account_id:1
            from_amount:1500
            datetime:1312149600000
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val nativeParsed = parser.parse(ByteArrayInputStream(nativeBackup.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(BackupFormat.FINTOZZI, nativeParsed.format)
        assertEquals(Amount(1_500L), nativeParsed.snapshot.accounts.single().totalAmount)
        assertEquals(Amount(50_000L), nativeParsed.snapshot.accounts.single().totalLimit)
        assertEquals(Amount(1_500L), nativeParsed.snapshot.transactions.single().fromAmount)
    }

    @Test
    fun `parses and round-trips per-account is_include_into_reports flag`() {
        val holoBackup = """
            PACKAGE:tw.tib.financisto
            VERSION_CODE:100
            VERSION_NAME:1.0
            DATABASE_VERSION:244
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:USD
            title:US Dollar
            symbol:${'$'}
            is_default:1
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:1
            title:Main Bank
            currency_id:1
            type:BANK
            is_include_into_totals:1
            is_include_into_reports:1
            creation_date:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:2
            title:Vacation Envelope
            currency_id:1
            type:CASH
            is_include_into_totals:1
            is_include_into_reports:0
            creation_date:1700000000000
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:3
            title:Legacy Account
            currency_id:1
            type:CASH
            creation_date:1700000000000
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(holoBackup.toByteArray(StandardCharsets.UTF_8)))
        val byId = parsed.snapshot.accounts.associateBy { it.id }
        assertTrue(byId.getValue(AccountId(1)).isIncludeIntoReports)
        assertFalse(byId.getValue(AccountId(2)).isIncludeIntoReports)
        assertTrue(byId.getValue(AccountId(2)).isIncludeIntoTotals)
        assertTrue(byId.getValue(AccountId(3)).isIncludeIntoReports)

        val plainBytes = ByteArrayOutputStream()
        serializer.write(
            outputStream = plainBytes,
            snapshot = parsed.snapshot,
            header = BackupHeader(packageName = "dev.jmakovicka.fintozzi"),
            useGzip = false,
        )
        val roundTripped = parser.parse(ByteArrayInputStream(plainBytes.toByteArray()))
        val rtById = roundTripped.snapshot.accounts.associateBy { it.id }
        assertTrue(rtById.getValue(AccountId(1)).isIncludeIntoReports)
        assertFalse(rtById.getValue(AccountId(2)).isIncludeIntoReports)
        assertTrue(rtById.getValue(AccountId(3)).isIncludeIntoReports)
    }

    @Test
    fun `discards dropped fields on parse and omits them on export`() {
        val backupWithDroppedFields = """
            PACKAGE:dev.jmakovicka.fintozzi
            VERSION_CODE:1
            VERSION_NAME:1.0
            DATABASE_VERSION:1
            #START
            ${'$'}ENTITY:currency
            id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            is_active:0
            sort_order:9
            ${'$'}${'$'}
            ${'$'}ENTITY:tag
            id:1
            title:Trip
            is_active:0
            sort_order:7
            ${'$'}${'$'}
            ${'$'}ENTITY:category
            id:1
            title:Food
            is_active:0
            sort_order:4
            ${'$'}${'$'}
            ${'$'}ENTITY:payee
            id:1
            title:Bakery
            last_category_id:1
            is_active:0
            sort_order:6
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            id:1
            title:Cash
            creation_datetime:1700000000000
            currency_id:1
            type:CASH
            is_active:0
            sort_order:3
            last_category_id:1
            closing_day:15
            payment_day:25
            ${'$'}${'$'}
            ${'$'}ENTITY:attribute
            id:1
            type:1
            title:Notes
            is_active:0
            sort_order:8
            ${'$'}${'$'}
            ${'$'}ENTITY:budget
            id:1
            title:Monthly
            currency_id:1
            amount:10000
            sort_order:5
            repeat:1
            is_current:0
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(backupWithDroppedFields.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(1, parsed.snapshot.currencies.size)
        assertEquals(1, parsed.snapshot.tags.size)
        assertEquals(1, parsed.snapshot.payees.size)
        assertEquals(1, parsed.snapshot.attributes.size)
        assertEquals(1, parsed.snapshot.budgets.size)
        assertEquals(4, parsed.snapshot.categories.single().sortOrder)
        assertEquals(3, parsed.snapshot.accounts.single().sortOrder)
        assertFalse(parsed.snapshot.accounts.single().isActive)
        assertFalse(parsed.snapshot.payees.single().isActive)
        assertFalse(parsed.snapshot.tags.single().isActive)

        val plainBytes = ByteArrayOutputStream()
        serializer.write(
            outputStream = plainBytes,
            snapshot = parsed.snapshot,
            header = BackupHeader(packageName = "dev.jmakovicka.fintozzi"),
            useGzip = false,
        )
        val plainText = plainBytes.toString(StandardCharsets.UTF_8.name())
        val recordsByEntity = plainText.split("\$ENTITY:").drop(1).associate { block ->
            val entity = block.substringBefore('\n').trim()
            entity to block
        }
        assertFalse(recordsByEntity.getValue("currency").contains("sort_order:"))
        assertFalse(recordsByEntity.getValue("currency").contains("is_active:"))
        assertFalse(recordsByEntity.getValue("tag").contains("sort_order:"))
        assertTrue(recordsByEntity.getValue("tag").contains("is_active:0"))
        assertFalse(recordsByEntity.getValue("payee").contains("sort_order:"))
        assertFalse(recordsByEntity.getValue("payee").contains("last_category_id:"))
        assertTrue(recordsByEntity.getValue("payee").contains("is_active:0"))
        assertFalse(recordsByEntity.getValue("attribute").contains("sort_order:"))
        assertFalse(recordsByEntity.getValue("attribute").contains("is_active:"))
        assertFalse(recordsByEntity.getValue("budget").contains("sort_order:"))
        assertFalse(recordsByEntity.getValue("budget").contains("repeat:"))
        assertFalse(recordsByEntity.getValue("budget").contains("is_current:"))
        assertTrue(recordsByEntity.getValue("category").contains("sort_order:4"))
        assertFalse(recordsByEntity.getValue("category").contains("is_active:"))
        assertTrue(recordsByEntity.getValue("account").contains("sort_order:3"))
        assertTrue(recordsByEntity.getValue("account").contains("is_active:0"))
        assertFalse(recordsByEntity.getValue("account").contains("last_category_id:"))
        assertFalse(recordsByEntity.getValue("account").contains("closing_day:"))
        assertFalse(recordsByEntity.getValue("account").contains("payment_day:"))
    }

    @Test
    fun `round-trips payee aliases and imports legacy holo escaped aliases without header flag`() {
        val legacyHoloBackup = """
            PACKAGE:tw.tib.financisto
            VERSION_CODE:200
            VERSION_NAME:2.0
            DATABASE_VERSION:220
            #START
            ${'$'}ENTITY:payee
            _id:7
            title:Albert
            aliases:ALBERT #12\nALBERT HYPERMARKET\n  albert #12
            is_active:1
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(legacyHoloBackup.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(1, parsed.snapshot.payees.size)
        val imported = parsed.snapshot.payees.single()
        assertEquals("Albert", imported.title)
        assertEquals("ALBERT #12\nALBERT HYPERMARKET", imported.aliases)

        val out = ByteArrayOutputStream()
        serializer.write(
            outputStream = out,
            snapshot = parsed.snapshot,
            header = BackupHeader(packageName = "dev.jmakovicka.fintozzi"),
            useGzip = false,
        )
        val reparsed = parser.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals("ALBERT #12\nALBERT HYPERMARKET", reparsed.snapshot.payees.single().aliases)
    }

    @Test
    fun `imports legacy holo sms_template and round-trips notification_template`() {
        val legacyBackup = """
            PACKAGE:tw.tib.financisto
            VERSION_CODE:200
            VERSION_NAME:2.0
            DATABASE_VERSION:220
            ESCAPED_NEWLINES:1
            #START
            ${'$'}ENTITY:currency
            _id:1
            name:USD
            title:US Dollar
            symbol:${'$'}
            is_default:1
            decimals:2
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:10
            title:Visa
            currency_id:1
            type:CREDIT_CARD
            ${'$'}${'$'}
            ${'$'}ENTITY:account
            _id:11
            title:Savings
            currency_id:1
            type:BANK
            ${'$'}${'$'}
            ${'$'}ENTITY:category
            _id:20
            title:Food
            left:1
            right:2
            type:0
            ${'$'}${'$'}
            ${'$'}ENTITY:payee
            _id:30
            title:Market
            ${'$'}${'$'}
            ${'$'}ENTITY:project
            _id:40
            title:Trip
            is_active:1
            ${'$'}${'$'}
            ${'$'}ENTITY:sms_template
            _id:101
            title:com.example.bank
            description:Card purchase
            template:Spent {{p}} at {{e}} with {{a}}
            note:Auto {{t}}
            category_id:20
            payee_id:30
            project_id:40
            location_id:999
            account_id:10
            to_account_id:-1
            is_income:0
            match_group_summary:1
            sort_order:3
            ${'$'}${'$'}
            ${'$'}ENTITY:sms_template
            _id:102
            title:Bank%
            template:Transfer {{p}}
            account_id:10
            to_account_id:11
            category_id:9999
            is_income:1
            sort_order:1
            ${'$'}${'$'}
            ${'$'}ENTITY:sms_template
            _id:103
            title:Incomplete Without Pattern
            ${'$'}${'$'}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(legacyBackup.toByteArray(StandardCharsets.UTF_8)))
        assertEquals(2, parsed.snapshot.notificationTemplates.size)

        val first = parsed.snapshot.notificationTemplates.first { it.id.value == 101L }
        assertEquals("com.example.bank", first.title)
        assertEquals("Card purchase", first.description)
        assertEquals("Spent {{p}} at {{e}} with {{a}}", first.template)
        assertEquals("Auto {{t}}", first.note)
        assertEquals(20L, first.categoryId?.value)
        assertEquals(30L, first.payeeId?.value)
        assertEquals(40L, first.tagId?.value)
        assertEquals(10L, first.accountId?.value)
        assertNull(first.toAccountId)
        assertFalse(first.isIncome)
        assertTrue(first.matchGroupSummary)
        assertTrue(first.isActive)
        assertEquals(3, first.sortOrder)

        val second = parsed.snapshot.notificationTemplates.first { it.id.value == 102L }
        assertEquals(10L, second.accountId?.value)
        assertEquals(11L, second.toAccountId?.value)
        assertNull(second.categoryId) // invalid FK dropped
        assertTrue(second.isIncome)

        // Round-trip with one disabled template
        val modified = parsed.snapshot.copy(
            notificationTemplates = parsed.snapshot.notificationTemplates.map {
                if (it.id.value == 102L) it.copy(isActive = false) else it
            },
        )
        val out = ByteArrayOutputStream()
        serializer.write(
            outputStream = out,
            snapshot = modified,
            header = BackupHeader(packageName = "dev.jmakovicka.fintozzi"),
            useGzip = false,
        )
        val reparsed = parser.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals(2, reparsed.snapshot.notificationTemplates.size)
        val reparsedSecond = reparsed.snapshot.notificationTemplates.first { it.id.value == 102L }
        assertFalse(reparsedSecond.isActive)
        assertEquals(11L, reparsedSecond.toAccountId?.value)
    }

    @Test
    fun `maps legacy attribute_id -1 DELETE_AFTER_EXPIRED and round-trips native delete_after_expired`() {
        val legacyBackup = """
            PACKAGE:ru.orangesoftware.financisto
            VERSION_CODE:100
            VERSION_NAME:1.7.3
            DATABASE_VERSION:225
            #START
            ${"$"}ENTITY:currency
            _id:1
            name:EUR
            title:Euro
            symbol:€
            is_default:1
            ${"$$"}
            ${"$"}ENTITY:account
            _id:10
            title:Checking
            currency_id:1
            total_amount:0
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:200
            from_account_id:10
            from_amount:-5000
            datetime:1780293600000
            is_template:2
            status:UR
            ${"$$"}
            ${"$"}ENTITY:transactions
            _id:201
            from_account_id:10
            from_amount:-3000
            datetime:1780293600000
            is_template:2
            status:UR
            ${"$$"}
            ${"$"}ENTITY:transaction_attribute
            transaction_id:200
            attribute_id:-1
            value:true
            ${"$$"}
            ${"$"}ENTITY:transaction_attribute
            transaction_id:201
            attribute_id:-1
            value:false
            ${"$$"}
            #END
        """.trimIndent()

        val parsed = parser.parse(ByteArrayInputStream(legacyBackup.toByteArray(StandardCharsets.UTF_8)))
        assertTrue(parsed.snapshot.transactionAttributes.isEmpty())
        val tx200 = parsed.snapshot.transactions.first { it.id.value == 200L }
        val tx201 = parsed.snapshot.transactions.first { it.id.value == 201L }
        assertTrue(tx200.deleteAfterExpired)
        assertFalse(tx201.deleteAfterExpired)

        // Native Fintozzi round-trip preserves deleteAfterExpired
        val out = ByteArrayOutputStream()
        serializer.write(
            outputStream = out,
            snapshot = parsed.snapshot,
            header = BackupHeader(packageName = "dev.jmakovicka.fintozzi"),
            useGzip = false,
        )
        val reparsed = parser.parse(ByteArrayInputStream(out.toByteArray()))
        assertTrue(reparsed.snapshot.transactions.first { it.id.value == 200L }.deleteAfterExpired)
        assertFalse(reparsed.snapshot.transactions.first { it.id.value == 201L }.deleteAfterExpired)
    }

    @Test
    fun `rejects non-backup input with BackupFormatException`() {
        val invalid = ByteArrayInputStream("hello world".toByteArray(StandardCharsets.UTF_8))
        assertThrows(BackupFormatException::class.java) {
            parser.parse(invalid)
        }
    }

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gz ->
            gz.write(text.toByteArray(StandardCharsets.UTF_8))
        }
        return out.toByteArray()
    }
}
