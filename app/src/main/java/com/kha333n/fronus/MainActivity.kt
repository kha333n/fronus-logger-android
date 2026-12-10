package com.kha333n.fronus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kha333n.fronus.data.Session
import com.kha333n.fronus.ui.AlertsScreen
import com.kha333n.fronus.ui.C
import com.kha333n.fronus.ui.ChartsScreen
import com.kha333n.fronus.ui.ControlScreen
import com.kha333n.fronus.ui.FronusTheme
import com.kha333n.fronus.ui.HomeScreen
import com.kha333n.fronus.ui.Icons
import com.kha333n.fronus.ui.LoginScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = (application as FronusApp).container.prefs
        setContent {
            FronusTheme {
                val session: Session? by prefs.session.collectAsStateWithLifecycle(initialValue = null)
                Box(Modifier.fillMaxSize().background(C.bg)) {
                    when {
                        session == null -> Unit
                        session?.token.isNullOrEmpty() -> LoginScreen(session?.server.orEmpty())
                        else -> MainScreens()
                    }
                }
            }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.sun),
    Tab("charts", "Charts", Icons.chart),
    Tab("control", "Control", Icons.sliders),
    Tab("alerts", "Alerts", Icons.bell),
)

@Composable
private fun MainScreens() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    Scaffold(
        containerColor = C.bg,
        bottomBar = {
            NavigationBar(containerColor = C.cardDeep) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = C.solar, selectedTextColor = C.solar, indicatorColor = C.card,
                            unselectedIconColor = C.muted, unselectedTextColor = C.muted,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(onOpenCharts = { nav.navigate("charts") }) }
            composable("charts") { ChartsScreen() }
            composable("control") { ControlScreen() }
            composable("alerts") { AlertsScreen() }
        }
    }
}
