package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ArenaBattleScreen
import com.example.ui.screens.HomeHangarScreen
import com.example.ui.screens.LobbyTeamScreen
import com.example.ui.theme.SkyshiftArenaTheme
import com.example.viewmodel.SkyshiftViewModel

const val ROUTE_HANGAR = "hangar"
const val ROUTE_LOBBY = "lobby"
const val ROUTE_ARENA = "arena"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SkyshiftArenaTheme {
                SkyshiftAppRoot()
            }
        }
    }
}

@Composable
fun SkyshiftAppRoot(viewModel: SkyshiftViewModel = viewModel()) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ROUTE_HANGAR) {
        composable(ROUTE_HANGAR) {
            HomeHangarScreen(
                viewModel = viewModel,
                onLaunchSolo = {
                    viewModel.startOrLateJoinMatch(isMultiplayer = false)
                    navController.navigate(ROUTE_ARENA)
                },
                onOpenMultiplayerLobby = {
                    navController.navigate(ROUTE_LOBBY)
                }
            )
        }
        composable(ROUTE_LOBBY) {
            LobbyTeamScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onLaunchMultiplayer = {
                    viewModel.startOrLateJoinMatch(isMultiplayer = true)
                    navController.navigate(ROUTE_ARENA)
                }
            )
        }
        composable(ROUTE_ARENA) {
            ArenaBattleScreen(
                viewModel = viewModel,
                onExitBattle = {
                    navController.popBackStack()
                }
            )
        }
    }
}
