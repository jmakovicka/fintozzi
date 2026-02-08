package dev.jmakovicka.fintozzi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import dev.jmakovicka.fintozzi.ui.menu.MenuScreen
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FintozziTheme {
                FintozziApp()
            }
        }
    }
}

@PreviewScreenSizes
@Composable
fun FintozziApp() {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.ACCOUNTS) }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            AppDestinations.entries.forEach {
                item(
                    icon = {
                        Icon(
                            it.icon,
                            contentDescription = it.label
                        )
                    },
                    label = { Text(it.label) },
                    selected = it == currentDestination,
                    onClick = { currentDestination = it }
                )
            }
        }
    ) {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            when (currentDestination) {
                AppDestinations.MENU -> MenuScreen(Modifier.padding(innerPadding))
                else -> {
                    Column(Modifier.padding(8.dp)) {
                        Greeting(
                            name = "Android " + currentDestination.label,
                            modifier = Modifier.padding(innerPadding)
                        )
                        Greeting(
                            name = "Android " + currentDestination.label,
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }
}

enum class AppDestinations(
    val label: String,
    val icon: ImageVector,
) {
    ACCOUNTS("Accounts", Icons.Default.AccountBox),
    BLOTTER("Blotter", Icons.AutoMirrored.Filled.List),
    BUDGETS("Budgets", Icons.Default.ShoppingCart),
    FAVORITES("Reports", Icons.Default.Info),
    MENU("Menu", Icons.Default.Menu),
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = AnnotatedString.fromHtml("Hello <b>sdfsdfsdf</b> $name!<p/><h1>gdfjgkdjgfl</h1>gdgdfg"),
        modifier = modifier
    )
}

@Preview(showBackground = true, showSystemUi = false)
@Composable
fun GreetingPreview() {
    FintozziTheme {
        Greeting("Android")
    }
}
