package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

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
            status = TransactionStatus.CLEARED,
        )

        val expectedSerialized = mapOf(
            "_id" to "1",
            "from_account_id" to "1",
            "to_account_id" to "2",
            "from_amount" to "100",
            "to_amount" to "200",
            "status" to "CL",
        )

        val serializedTransaction = transactionSerializer.serialize(transaction)

        assertEquals(expectedSerialized, serializedTransaction)
    }

    @Test
    fun `deserialize map to entity`() {
        val transactionSerializer = EntitySerialization<Transaction>()

        val expectedTransaction = Transaction(
            id = TransactionId(1),
            // Mandatory fields
            fromAccountId = AccountId(1),
            toAccountId = AccountId(2),
            // Optional fields
            fromAmount = 100,
            toAmount = 200,
            status = TransactionStatus.RECONCILED,
        )

        val serializedTransaction = mapOf(
            "_id" to "1",
            "from_account_id" to "1",
            "to_account_id" to "2",
            "from_amount" to "100",
            "to_amount" to "200",
            "status" to "RC",
            "foobar" to "baz", // Ignored
            )

        val transaction = transactionSerializer.deserialize(serializedTransaction)

        assertEquals(expectedTransaction, transaction)
    }
}