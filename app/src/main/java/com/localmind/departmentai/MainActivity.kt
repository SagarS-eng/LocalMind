package com.localmind.departmentai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.localmind.departmentai.ui.navigation.LocalMindNavGraph
import com.localmind.departmentai.ui.theme.LocalMindTheme
import com.localmind.departmentai.ui.theme.tokensForTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LocalMindApp

        setContent {
            var activeTheme by remember {
                mutableStateOf(app.preferencesStore.loadSettings().colorTheme)
            }
            val tokens = tokensForTheme(activeTheme)

            LaunchedEffect(activeTheme) {
                val bgArgb = tokens.background.toArgb()
                if (tokens.isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(bgArgb),
                        navigationBarStyle = SystemBarStyle.dark(bgArgb)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(bgArgb, bgArgb),
                        navigationBarStyle = SystemBarStyle.light(bgArgb, bgArgb)
                    )
                }
            }

            LocalMindTheme(colorTheme = activeTheme) {
                LocalMindNavGraph(
                    app = app,
                    onThemeChanged = { activeTheme = it }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as LocalMindApp
        // Reconnect model seamlessly if Android reclaimed memory while backgrounded
        app.refreshModelStatusAndAutoLoad()
    }
}
