package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import java.util.Locale

@Immutable
data class TagBadgeUiModel(
    val id: TagId,
    val title: String,
    val color: Int? = null,
)

fun resolveTagBadges(
    tagIds: List<TagId>,
    tagsById: Map<TagId, Tag>,
): List<TagBadgeUiModel> = tagIds
    .asSequence()
    .mapNotNull { id ->
        val tag = tagsById[id] ?: return@mapNotNull null
        val title = tag.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        TagBadgeUiModel(id = tag.id, title = title, color = tag.color)
    }
    .distinctBy { it.id }
    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    .toList()

/**
 * Curated Material-inspired ARGB color palette offered in the tag editor.
 */
val TAG_COLOR_PALETTE: List<Int> = listOf(
    0xFFE53935.toInt(), // Red
    0xFFFB8C00.toInt(), // Orange
    0xFFFDD835.toInt(), // Amber
    0xFF43A047.toInt(), // Green
    0xFF00897B.toInt(), // Teal
    0xFF039BE5.toInt(), // Light Blue
    0xFF3949AB.toInt(), // Indigo
    0xFF8E24AA.toInt(), // Purple
    0xFFD81B60.toInt(), // Pink
    0xFF6D4C41.toInt(), // Brown
)

fun Tag.displayTitle(): String =
    title?.trim()?.takeIf(String::isNotEmpty) ?: "#${id.value}"

/**
 * Small circular indicator showing a tag's custom ARGB [colorArgb] or a neutral fallback tint.
 */
@Composable
fun TagColorDot(
    colorArgb: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 10.dp,
) {
    val dotColor = colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.outline
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(dotColor),
    )
}

/**
 * Compact pill displaying a tag title with a subtle tint derived from [colorArgb] when set.
 */
@Composable
fun TagPill(
    title: String,
    colorArgb: Int?,
    modifier: Modifier = Modifier,
) {
    val accent = colorArgb?.let { Color(it) }
    val containerColor = accent?.copy(alpha = 0.14f) ?: MaterialTheme.colorScheme.secondaryContainer
    val borderColor = accent?.copy(alpha = 0.35f) ?: Color.Transparent
    val textColor = if (accent != null) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        border = if (accent != null) BorderStroke(Dp.Hairline, borderColor) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (accent != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Color swatch selector used when creating or editing a [Tag].
 */
@Composable
fun TagColorPicker(
    selectedColor: Int?,
    onColorSelected: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = if (selectedColor != null && selectedColor !in TAG_COLOR_PALETTE) {
        listOf(selectedColor) + TAG_COLOR_PALETTE
    } else {
        TAG_COLOR_PALETTE
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.tag_edit_color_label),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Default (no custom color) swatch
            val isDefaultSelected = selectedColor == null
            val defaultColorDescription = stringResource(R.string.tag_edit_color_default)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = defaultColorDescription }
                    .selectable(
                        selected = isDefaultSelected,
                        role = Role.RadioButton,
                        onClick = { onColorSelected(null) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            width = if (isDefaultSelected) 2.5.dp else 1.dp,
                            color = if (isDefaultSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isDefaultSelected) Icons.Default.Check else Icons.Default.Block,
                        contentDescription = null,
                        tint = if (isDefaultSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            for (argb in palette) {
                val swatchColor = Color(argb)
                val isSelected = selectedColor == argb
                val checkTint = if (swatchColor.luminance() > 0.5f) Color.Black else Color.White
                val hexLabel = String.format(Locale.ROOT, "#%06X", argb and 0xFFFFFF)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = hexLabel }
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onColorSelected(argb) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    Color.Black.copy(alpha = 0.12f)
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = checkTint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
