package com.partsez.kitapchy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.partsez.kitapchy.data.BookStore
import com.partsez.kitapchy.data.Images
import com.partsez.kitapchy.ui.yazmak.BookScreen
import com.partsez.kitapchy.ui.tekje.ShelfScreen
import com.partsez.kitapchy.ui.theme.KitapTheme

class MainActivity : ComponentActivity() {
    private lateinit var store: BookStore

    override fun onStop() {
        store.sync()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Images.init(applicationContext)
        store = BookStore(applicationContext)
        val prefs = getSharedPreferences("sazlamalar", MODE_PRIVATE)
        setContent {
            var night by remember { mutableStateOf(prefs.getBoolean("night", false)) }
            LaunchedEffect(night) {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !night
                    isAppearanceLightNavigationBars = !night
                }
            }
            KitapTheme(night) {
                var openId by rememberSaveable { mutableStateOf<Long?>(null) }
                val id = openId
                if (id == null) ShelfScreen(store, night, {
                    night = !night
                    prefs.edit().putBoolean("night", night).apply()
                }) { openId = it }
                else BookScreen(store, id) { openId = null }
            }
        }
    }
}
