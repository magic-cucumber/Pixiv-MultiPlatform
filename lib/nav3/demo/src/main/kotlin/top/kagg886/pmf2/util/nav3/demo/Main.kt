package top.kagg886.pmf2.util.nav3.demo

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

public fun main(): Unit = application {
    Window(
        title = "Nav3 Demo",
        state = rememberWindowState(width = 560.dp, height = 840.dp),
        onCloseRequest = ::exitApplication,
    ) {
        window.minimumSize = Dimension(420, 640)
        DemoApp()
    }
}
