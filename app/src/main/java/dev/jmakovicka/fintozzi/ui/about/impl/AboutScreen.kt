package dev.jmakovicka.fintozzi.ui.about.impl

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class AboutTab(@StringRes val labelRes: Int) {
    ABOUT(R.string.about_tab_about),
    LICENSE(R.string.about_tab_license),
}

@Composable
internal fun AboutScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val versionName = remember(context) { resolveAppVersionName(context) }

    val licenseParagraphs by produceState<List<String>?>(initialValue = null, key1 = resources) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                resources.openRawResource(R.raw.gpl_v2)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                    .split("\n\n")
                    .map { it.trimEnd() }
            }.getOrDefault(emptyList())
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(AboutTab.ABOUT) }

    AboutScreenContent(
        selectedTab = selectedTab,
        versionName = versionName,
        licenseParagraphs = licenseParagraphs,
        onTabSelected = { selectedTab = it },
        onOpenUrl = { url ->
            try {
                uriHandler.openUri(url)
            } catch (_: Exception) {
            }
        },
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@Composable
internal fun AboutScreenContent(
    selectedTab: AboutTab,
    versionName: String?,
    licenseParagraphs: List<String>?,
    onTabSelected: (AboutTab) -> Unit,
    onOpenUrl: (String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.about_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
            windowInsets = WindowInsets(0),
        )

        PrimaryTabRow(
            selectedTabIndex = selectedTab.ordinal,
        ) {
            AboutTab.entries.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { onTabSelected(tab) },
                    text = {
                        Text(
                            text = stringResource(tab.labelRes),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }

        when (selectedTab) {
            AboutTab.ABOUT -> AboutTabContent(
                versionName = versionName,
                onOpenUrl = onOpenUrl,
                onOpenLicenseTab = { onTabSelected(AboutTab.LICENSE) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
            AboutTab.LICENSE -> LicenseTabContent(
                paragraphs = licenseParagraphs,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AboutTabContent(
    versionName: String?,
    onOpenUrl: (String) -> Unit,
    onOpenLicenseTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val repositoryUrl = stringResource(R.string.about_repository_url)
    val privacyPolicyUrl = stringResource(R.string.about_privacy_policy_url)

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // App header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(56.dp),
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!versionName.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.about_version_format, versionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Description
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.about_tagline),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.about_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Metadata card
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val transparentColors = ListItemDefaults.colors(containerColor = Color.Transparent)
            Column(modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    colors = transparentColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(text = stringResource(R.string.about_author_name))
                    },
                ) {
                    Text(text = stringResource(R.string.about_author_label))
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                ListItem(
                    onClick = { onOpenUrl(repositoryUrl) },
                    colors = transparentColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = repositoryUrl,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(text = stringResource(R.string.about_source_code_label))
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                ListItem(
                    onClick = { onOpenUrl(privacyPolicyUrl) },
                    colors = transparentColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.PrivacyTip,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = privacyPolicyUrl,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(text = stringResource(R.string.about_privacy_policy_label))
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                ListItem(
                    onClick = onOpenLicenseTab,
                    colors = transparentColors,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Gavel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = {
                        Text(text = stringResource(R.string.about_license_summary))
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(text = stringResource(R.string.about_tab_license))
                }
            }
        }
    }
}

@Composable
private fun LicenseTabContent(
    paragraphs: List<String>?,
    modifier: Modifier = Modifier,
) {
    if (paragraphs == null) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    SelectionContainer(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                items = paragraphs,
                key = { index, _ -> index },
            ) { _, paragraph ->
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun resolveAppVersionName(context: Context): String? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0),
        ).versionName
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
}.getOrNull()

@Preview(showBackground = true)
@Composable
private fun AboutScreenPreview() {
    FintozziTheme {
        Surface {
            AboutScreenContent(
                selectedTab = AboutTab.ABOUT,
                versionName = "1.0",
                licenseParagraphs = emptyList(),
                onTabSelected = {},
                onOpenUrl = {},
                onNavigateBack = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AboutLicenseTabPreview() {
    FintozziTheme {
        Surface {
            AboutScreenContent(
                selectedTab = AboutTab.LICENSE,
                versionName = "1.0",
                licenseParagraphs = listOf(
                    "GNU GENERAL PUBLIC LICENSE\nVersion 2, June 1991",
                    "Copyright (C) 1989, 1991 Free Software Foundation, Inc., <https://fsf.org/>\nEveryone is permitted to copy and distribute verbatim copies of this license document, but changing it is not allowed.",
                ),
                onTabSelected = {},
                onOpenUrl = {},
                onNavigateBack = {},
            )
        }
    }
}
