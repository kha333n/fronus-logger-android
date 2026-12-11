package com.kha333n.fronus

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.kha333n.fronus.ui.DetailsScreen
import com.kha333n.fronus.ui.FronusTheme
import com.kha333n.fronus.ui.HomeScreen
import com.kha333n.fronus.ui.Icons
import com.kha333n.fronus.ui.LoginScreen
import com.kha333n.fronus.ui.NavItem
import com.kha333n.fronus.ui.PillNav

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val prefs = (application as FronusApp).container.prefs
        setContent {
            FronusTheme {
                val session: Session? by prefs.session.collectAsStateWithLifecycle(initialValue = null)
                Box(Modifier.fillMaxSize().background(C.bg)) {
                    when {
                        session == null -> Unit
                        session?.token.isNullOrEmpty() -> Box(Modifier.statusBarsPadding()) { LoginScreen(session?.server.orEmpty()) }
                        else -> MainScreens()
                    }
                }
            }
        }
    }
}

private val tabs = listOf(
    NavItem("home", "Home", Icons.home),
    NavItem("charts", "Charts", Icons.charts),
    NavItem("control", "Control", Icons.control),
    NavItem("alerts", "Alerts", Icons.bell),
)

@Composable
private fun MainScreens() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val current = if (route == "details") "home" else route ?: "home"
    fun open(tab: String) = nav.navigate(tab) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = "home", modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            composable("home") { HomeScreen(onOpenDetails = { nav.navigate("details") }, onOpenAlerts = { open("alerts") }) }
            composable("charts") { ChartsScreen() }
            composable("control") { ControlScreen() }
            composable("alerts") { AlertsScreen() }
            composable("details") { DetailsScreen(onBack = { nav.popBackStack() }, onOpenControl = { open("control") }) }
        }
        // Fades content out under the floating navigation and the system buttons.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(0f to C.bg.copy(alpha = 0f), 0.35f to C.bg.copy(alpha = 0.9f), 0.5f to C.bg, 1f to C.bg))
                .navigationBarsPadding().height(72.dp),
        )
        PillNav(
            tabs, current,
            onSelect = { if (route == "details" && it.route == "home") nav.popBackStack() else open(it.route) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
