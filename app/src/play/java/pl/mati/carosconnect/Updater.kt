package pl.mati.carosconnect

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

/** Wersja z Google Play: aktualizacje robi sam sklep, aplikacja niczego nie pobiera ani nie instaluje. */
object Updater {

    sealed class State {
        object Idle : State()
        object Checking : State()
        object UpToDate : State()
        data class Available(val name: String, val url: String, val notes: Changelog.Entry? = null) : State()
        data class Downloading(val progress: Float) : State()
        data class Error(val msg: String) : State()
    }

    val state = MutableStateFlow<State>(State.Idle)
    val beta = MutableStateFlow(false)

    fun init(@Suppress("UNUSED_PARAMETER") ctx: Context) {}
    fun setBeta(@Suppress("UNUSED_PARAMETER") ctx: Context, @Suppress("UNUSED_PARAMETER") v: Boolean) {}
    fun check(@Suppress("UNUSED_PARAMETER") silent: Boolean) {}

    /** Strona aplikacji w Google Play. */
    fun downloadAndInstall(ctx: Context) {
        for (u in listOf("market://details?id=", "https://play.google.com/store/apps/details?id=")) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
    }
}
