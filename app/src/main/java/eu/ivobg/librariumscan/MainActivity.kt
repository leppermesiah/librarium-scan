package eu.ivobg.librariumscan

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import eu.ivobg.librariumscan.ui.AppNav
import eu.ivobg.librariumscan.ui.LibrariumTheme

class MainActivity : AppCompatActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LibrariumTheme { AppNav(vm) }
        }
    }
}
