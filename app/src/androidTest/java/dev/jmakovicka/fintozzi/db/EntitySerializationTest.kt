package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import org.junit.Assert.assertEquals
import org.junit.Test

class EntitySerializationTest {

    @Test
    fun `serialize entity to map`() {
        val transactionSerializer = EntitySerialization<TransactionEntity>()

        val transaction = TransactionEntity(
            id = TransactionId(1),
            // Mandatory fields
            fromAccountId = AccountId(1),
            toAccountId = AccountId(2),
            // Optional fields
            fromAmount = 100,
            toAmount = 200,
        )

        val expectedSerialized = mapOf(
            "_id" to "1",
            "from_account_id" to "1",
            "to_account_id" to "2",
            "from_amount" to "100",
            "to_amount" to "200",
        )

        val serializedTransaction = transactionSerializer.serialize(transaction)

        assertEquals(expectedSerialized, serializedTransaction)
    }

    @Test
    fun `deserialize map to entity`() {
        val transactionSerializer = EntitySerialization<TransactionEntity>()

        val expectedTransaction = TransactionEntity(
            id = TransactionId(1),
            // Mandatory fields
            fromAccountId = AccountId(1),
            toAccountId = AccountId(2),
            // Optional fields
            fromAmount = 100,
            toAmount = 200,
        )

        val serializedTransaction = mapOf(
            "_id" to "1",
            "from_account_id" to "1",
            "to_account_id" to "2",
            "from_amount" to "100",
            "to_amount" to "200",
            "foobar" to "baz", // Ignored
            )

        val transaction = transactionSerializer.deserialize(serializedTransaction)

        assertEquals(expectedTransaction, transaction)
    }
}