package dev.jmakovicka.fintozzi.data.attribute

import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AttributeModelsTest {

    @Test
    fun `parse and normalize list values trim and drop empty entries`() {
        assertEquals(emptyList<String>(), AttributeValueCodec.parseListOptions(null))
        assertEquals(emptyList<String>(), AttributeValueCodec.parseListOptions("  ; ; "))
        assertEquals(
            listOf("Petrol", "Diesel", "EV"),
            AttributeValueCodec.parseListOptions(" Petrol ; ; Diesel;EV ; "),
        )
        assertEquals(
            "Petrol;Diesel;EV",
            AttributeValueCodec.normalizeListValues(" Petrol ; ; Diesel;EV ; "),
        )
        assertNull(AttributeValueCodec.normalizeListValues(" ; "))
    }

    @Test
    fun `encode list options trims strips delimiters and drops blank entries`() {
        assertNull(AttributeValueCodec.encodeListOptions(emptyList()))
        assertNull(AttributeValueCodec.encodeListOptions(listOf("", "   ", ";")))
        assertEquals(
            "Petrol;Diesel;EV",
            AttributeValueCodec.encodeListOptions(listOf(" Petrol ", "", "Die;sel", "  ", "EV;")),
        )
        assertEquals("Cash", AttributeValueCodec.sanitizeListOption("  Ca;sh  "))
    }

    @Test
    fun `checkbox labels parse encode and validate partial input`() {
        assertEquals("" to "", AttributeValueCodec.parseCheckboxLabels(null))
        assertEquals("Attached" to "Missing", AttributeValueCodec.parseCheckboxLabels(" Attached ; Missing "))
        assertEquals("OnlyYes" to "", AttributeValueCodec.parseCheckboxLabels("OnlyYes"))

        assertFalse(AttributeValueCodec.isCheckboxLabelsPartiallyFilled("", ""))
        assertFalse(AttributeValueCodec.isCheckboxLabelsPartiallyFilled("Attached", "Missing"))
        assertTrue(AttributeValueCodec.isCheckboxLabelsPartiallyFilled("Attached", ""))
        assertTrue(AttributeValueCodec.isCheckboxLabelsPartiallyFilled("   ", "Missing"))

        assertNull(AttributeValueCodec.encodeCheckboxLabels("", ""))
        assertNull(AttributeValueCodec.encodeCheckboxLabels("Yes", ""))
        assertEquals("Attached;Missing", AttributeValueCodec.encodeCheckboxLabels(" Attached; ", " Missing "))
    }

    @Test
    fun `parse checkbox default accepts true and one only`() {
        assertTrue(AttributeValueCodec.parseCheckboxDefault("true"))
        assertTrue(AttributeValueCodec.parseCheckboxDefault(" TRUE "))
        assertTrue(AttributeValueCodec.parseCheckboxDefault("1"))
        assertFalse(AttributeValueCodec.parseCheckboxDefault("false"))
        assertFalse(AttributeValueCodec.parseCheckboxDefault("0"))
        assertFalse(AttributeValueCodec.parseCheckboxDefault(""))
        assertFalse(AttributeValueCodec.parseCheckboxDefault(null))
    }

    @Test
    fun `format default value uses custom checkbox labels or fallbacks`() {
        val customChecked = Attribute(
            id = AttributeId(1L),
            type = AttributeType.CHECKBOX,
            title = "Receipt",
            listValues = "Attached;Missing",
            defaultValue = "true",
        )
        assertEquals(
            "Attached",
            AttributeValueCodec.formatDefaultValueForDisplay(customChecked, "Yes", "No"),
        )
        assertEquals(
            "Missing",
            AttributeValueCodec.formatDefaultValueForDisplay(
                customChecked.copy(defaultValue = "false"),
                "Yes",
                "No",
            ),
        )

        val defaultLabels = Attribute(
            id = AttributeId(2L),
            type = AttributeType.CHECKBOX,
            title = "Tax deductible",
            listValues = null,
            defaultValue = "1",
        )
        assertEquals(
            "Yes",
            AttributeValueCodec.formatDefaultValueForDisplay(defaultLabels, "Yes", "No"),
        )
        assertEquals(
            "No",
            AttributeValueCodec.formatDefaultValueForDisplay(
                defaultLabels.copy(defaultValue = null),
                "Yes",
                "No",
            ),
        )

        val textAttr = Attribute(
            id = AttributeId(3L),
            type = AttributeType.TEXT,
            title = "Note",
            defaultValue = "  INV-  ",
        )
        assertEquals("INV-", AttributeValueCodec.formatDefaultValueForDisplay(textAttr, "Yes", "No"))
        assertNull(
            AttributeValueCodec.formatDefaultValueForDisplay(
                textAttr.copy(defaultValue = "   "),
                "Yes",
                "No",
            ),
        )
    }

    @Test
    fun `editable fields normalized enforces type rules`() {
        val textNormalized = AttributeEditableFields(
            title = "  Order ID  ",
            type = AttributeType.TEXT,
            listValues = "stale;values",
            defaultValue = "  ABC  ",
        ).normalized()
        assertEquals("Order ID", textNormalized.title)
        assertNull(textNormalized.listValues)
        assertEquals("ABC", textNormalized.defaultValue)

        val numberNormalized = AttributeEditableFields(
            title = "Odometer",
            type = AttributeType.NUMBER,
            listValues = "ignored",
            defaultValue = "   ",
        ).normalized()
        assertNull(numberNormalized.listValues)
        assertNull(numberNormalized.defaultValue)

        val listNormalized = AttributeEditableFields(
            title = "Fuel",
            type = AttributeType.LIST,
            listValues = " Petrol ; Diesel ; ",
            defaultValue = " Petrol ",
        ).normalized()
        assertEquals("Petrol;Diesel", listNormalized.listValues)
        assertEquals("Petrol", listNormalized.defaultValue)

        val checkboxNormalized = AttributeEditableFields(
            title = "Receipt",
            type = AttributeType.CHECKBOX,
            listValues = " Attached ; Missing ",
            defaultValue = "1",
        ).normalized()
        assertEquals("Attached;Missing", checkboxNormalized.listValues)
        assertEquals("true", checkboxNormalized.defaultValue)

        val checkboxNoCustomLabels = AttributeEditableFields(
            title = "Reimbursable",
            type = AttributeType.CHECKBOX,
            listValues = "OnlyOne",
            defaultValue = null,
        ).normalized()
        assertNull(checkboxNoCustomLabels.listValues)
        assertEquals("false", checkboxNoCustomLabels.defaultValue)
    }
}
