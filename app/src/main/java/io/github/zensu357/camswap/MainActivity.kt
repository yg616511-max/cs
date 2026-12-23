package io.github.zensu357.camswap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.zensu357.camswap.ui.HomeScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        EngineModeManager.init(this)

        val streamController = App.instance.streamAudioSyncController

        setContent {
            CamSwapProRoot(streamController = streamController)
        }
    }
}

@Composable
private fun CamSwapProRoot(streamController: StreamAudioSyncController) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                    label = { Text("首页") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.VideoLibrary, contentDescription = null) },
                    label = { Text("管理") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text("设置") }
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            0 -> HomeScreen(
                streamController = streamController,
                onNavigateManage = { selectedTab = 1 },
                onNavigateSettings = { selectedTab = 2 }
            )
            1 -> androidx.compose.foundation.layout.Box(
                modifier = Modifier.padding(innerPadding)
            ) {
                Text("媒体库 / 音频管理（请合并原 ManageScreen.kt 并绑定 MediaManagerViewModel）")
            }
            else -> androidx.compose.foundation.layout.Box(
                modifier = Modifier.padding(innerPadding)
            ) {
                Text("高级设置（请合并原 SettingsScreen.kt 并接入 EngineModeManager）")
            }
        }
    }
}
