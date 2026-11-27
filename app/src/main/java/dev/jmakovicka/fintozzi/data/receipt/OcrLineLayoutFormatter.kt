package dev.jmakovicka.fintozzi.data.receipt

import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin representation of an OCR text line with its axis-aligned bounding box in image
 * pixel coordinates.
 */
data class OcrLineBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val height: Int
        get() = max(1, bottom - top)

    val centerY: Float
        get() = (top + bottom) / 2f
}

/**
 * Reconstructs reading-order rows from OCR bounding boxes so tabular receipt columns
 * (such as item labels on the left and amounts on the right) stay on the same line.
 */
object OcrLineLayoutFormatter {

    private const val ROW_MERGE_HEIGHT_RATIO = 0.6f

    /**
     * Groups [lines] whose vertical centers lie within [ROW_MERGE_HEIGHT_RATIO] of the row's
     * average line height, orders each row left-to-right, and joins rows top-to-bottom.
     */
    fun formatLines(lines: List<OcrLineBox>): String {
        val nonBlank = lines
            .mapNotNull { box ->
                val cleaned = box.text.trim()
                if (cleaned.isEmpty()) null else box.copy(text = cleaned)
            }
        if (nonBlank.isEmpty()) return ""

        val sortedByY = nonBlank.sortedWith(
            compareBy<OcrLineBox> { it.centerY }.thenBy { it.left },
        )

        val rows = ArrayList<MutableList<OcrLineBox>>()
        val rowMeanCenterY = ArrayList<Float>()
        val rowMeanHeight = ArrayList<Float>()

        for (box in sortedByY) {
            var matchedRowIndex = -1
            var bestDistance = Float.MAX_VALUE
            for (i in rows.indices) {
                val tolerance = max(rowMeanHeight[i], box.height.toFloat()) * ROW_MERGE_HEIGHT_RATIO
                val distance = abs(box.centerY - rowMeanCenterY[i])
                if (distance <= tolerance && distance < bestDistance) {
                    bestDistance = distance
                    matchedRowIndex = i
                }
            }

            if (matchedRowIndex >= 0) {
                val row = rows[matchedRowIndex]
                row.add(box)
                val count = row.size.toFloat()
                rowMeanCenterY[matchedRowIndex] =
                    ((rowMeanCenterY[matchedRowIndex] * (count - 1f)) + box.centerY) / count
                rowMeanHeight[matchedRowIndex] =
                    ((rowMeanHeight[matchedRowIndex] * (count - 1f)) + box.height) / count
            } else {
                rows.add(mutableListOf(box))
                rowMeanCenterY.add(box.centerY)
                rowMeanHeight.add(box.height.toFloat())
            }
        }

        val orderedRowIndices = rows.indices.sortedBy { rowMeanCenterY[it] }
        return buildString {
            for ((outIdx, rowIdx) in orderedRowIndices.withIndex()) {
                if (outIdx > 0) append('\n')
                val rowText = rows[rowIdx]
                    .sortedBy { it.left }
                    .joinToString(separator = "  ") { it.text }
                append(rowText)
            }
        }
    }
}
