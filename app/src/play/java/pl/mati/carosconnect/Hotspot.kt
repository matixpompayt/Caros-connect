package pl.mati.carosconnect

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable

/** Hotspot dla radia jest na razie tylko w wersji z GitHuba (potrzebuje zgody „Ułatwienia dostępu”). */
object Hotspot {
    const val available = false
    fun init(ctx: Context) {}
    fun onLinked(ctx: Context, fresh: Boolean = false) {}
    fun onGone(ctx: Context) {}
    fun settingsIntent(ctx: Context): Intent = Intent(android.provider.Settings.ACTION_SETTINGS)
}

@Composable
fun HotspotPage(preview: Boolean? = null) {}
