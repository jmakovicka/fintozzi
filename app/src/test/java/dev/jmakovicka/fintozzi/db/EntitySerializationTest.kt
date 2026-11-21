package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EntitySerializationTest {

    @Test
    fun `serialize entity to map`() {
        val transactionSerializer = EntitySerialization<Transaction>()

        val transaction = Transaction(
            id = TransactionId(1),
            // Mandatory fields
            fromAccountId = AccountId(1),
            toAccountId = AccountId(2),
            // Optional fields
            fromAmount = 100,
            toAmount = 200,
            type = TransactionType.TEMPLATE,
            status = TransactionStatus.CLEARED,
        )

        val expectedSerialized = mapOf(
            "_id" to "1",
            "from_account_id" to "1",
            "to_account_id" to "2",
            "from_amount" to "100",
            "to_amount" to "200",
            "type" to "1",
            "status" to "CL",
        )

        val serializedTransaction = transactionSerializer.serialize(transaction)

        assertEquals(expectedSerialized, serializedTransaction)
    }

    @Test
    fun `deserialize map to entity`() {
        val reportedUnknown = mutableListOf<Pair<String, List<String>>>()
        val transactionSerializer = EntitySerialization<Transaction> { name, keys ->
            reportedUnknown += name to keys
        }

        val expectedTransaction = Transaction(
            id = TransactionId(1),
            // Mandatory fields
            fromAccountId = AccountId(1),
            toAccountId = AccountId(2),
            // Optional fields
            fromAmount = 100,
            toAmount = 200,
            type = TransactionType.SCHEDULED,
            status = TransactionStatus.RECONCILED,
        )

        val serializedTransaction = mapOf(
            "_id" to "1",
            "from_account_id" to "1",
            "to_account_id" to "2",
            "from_amount" to "100",
            "to_amount" to "200",
            "type" to "2",
            "status" to "RC",
            "foobar" to "baz", // Ignored
        )

        val transaction = transactionSerializer.deserialize(serializedTransaction)

        assertEquals(expectedTransaction, transaction)
        assertEquals(listOf("Transaction" to listOf("foobar")), reportedUnknown)
    }

    @Test
    fun `serialize and deserialize category with CategoryType`() {
        val categorySerializer = EntitySerialization<Category>()

        val category = Category(
            id = CategoryId(5),
            title = "Salary",
            type = CategoryType.INCOME,
        )

        val serialized = categorySerializer.serialize(category)
        assertEquals(
            mapOf(
                "_id" to "5",
                "title" to "Salary",
                "type" to "1",
            ),
            serialized
        )

        val deserialized = categorySerializer.deserialize(serialized)
        assertEquals(category, deserialized)
    }

    @Test
    fun `serialize and deserialize currency with SymbolFormat`() {
        val currencySerializer = EntitySerialization<Currency>()

        val currency = Currency(
            id = CurrencyId(1),
            name = "USD",
            title = "US Dollar",
            symbol = "$",
            symbolFormat = SymbolFormat.LEFT_SPACE,
        )

        val serialized = currencySerializer.serialize(currency)
        assertEquals(
            mapOf(
                "_id" to "1",
                "name" to "USD",
                "title" to "US Dollar",
                "symbol" to "$",
                "symbol_format" to "LS",
            ),
            serialized
        )

        val deserialized = currencySerializer.deserialize(serialized)
        assertEquals(currency, deserialized)
    }

    @Test
    fun `serialize and deserialize attribute with AttributeType`() {
        val attributeSerializer = EntitySerialization<Attribute>()

        val attribute = Attribute(
            id = AttributeId(3),
            title = "Receipt",
            type = AttributeType.CHECKBOX,
        )

        val serialized = attributeSerializer.serialize(attribute)
        assertEquals(
            mapOf(
                "_id" to "3",
                "title" to "Receipt",
                "type" to "4",
            ),
            serialized
        )

        val deserialized = attributeSerializer.deserialize(serialized)
        assertEquals(attribute, deserialized)
    }
}