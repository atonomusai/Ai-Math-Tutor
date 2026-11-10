package com.autonoumus.ai.aitutormathhelpertimeline.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.autonoumus.ai.aitutormathhelpertimeline.ui.PlaceholderScreen

@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = Splash) {
        composable<Splash> {
            PlaceholderScreen(title = "Splash", subtitle = "Day 8") {
                navController.navigate(Tools) { popUpTo(Splash) { inclusive = true } }
            }
        }
        composable<GetStarted> { PlaceholderScreen("Get Started", "Day 8") }
        composable<NotificationPermission> { PlaceholderScreen("Notification Permission", "Day 8") }
        composable<Onboarding> { PlaceholderScreen("Onboarding", "Day 9") }

        composable<Tools> {
            PlaceholderScreen("Tools", "Day 10 · tap to open AI Tutor") {
                navController.navigate(Chat(featureId = "ai_tutor"))
            }
        }
        composable<ScanSolve> { PlaceholderScreen("Scan & Solve", "Days 14–21") }
        composable<History> { PlaceholderScreen("History", "Day 13") }
        composable<Bookmarks> { PlaceholderScreen("Bookmarks", "Day 13") }
        composable<Settings> { PlaceholderScreen("Settings", "Days 36–37") }
        composable<Purchase> { PlaceholderScreen("Purchase", "Day 37") }

        composable<Chat> { entry ->
            val route = entry.toRoute<Chat>()
            PlaceholderScreen("Chat: ${route.featureId}", "Days 11–12")
        }
        composable<ToolForm> { entry ->
            val route = entry.toRoute<ToolForm>()
            PlaceholderScreen("Tool: ${route.featureId}", "Day 22")
        }
    }
}
