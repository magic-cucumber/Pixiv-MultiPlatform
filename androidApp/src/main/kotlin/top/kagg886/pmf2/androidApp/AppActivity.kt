package top.kagg886.pmf2.androidApp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import top.kagg886.pmf2.App
import top.kagg886.pmf2.LocalDatabase

public class AppActivity : ComponentActivity() {
    protected override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val db = (application as PMFApplication).database
            CompositionLocalProvider(LocalDatabase provides db) {
                App()
            }
        }
    }
}
