package pl.mati.carosconnect

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/** Każdy napis CAR OS Connect: po angielsku przechodzi przez słownik ([Lang]). Nie importuj material3.Text w tym pakiecie. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) = androidx.compose.material3.Text(
    Lang.tr(text), modifier, color, fontSize, fontStyle, fontWeight, fontFamily ?: style.fontFamily ?: AppFont, letterSpacing, textDecoration, textAlign,
    lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style,
)

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) = androidx.compose.material3.Text(
    text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily ?: style.fontFamily ?: AppFont, letterSpacing, textDecoration, textAlign,
    lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout = { onTextLayout?.invoke(it) }, style = style,
)

/** Krótki komunikat systemowy w wybranym języku. */
object LangToast {
    fun makeText(ctx: android.content.Context, text: CharSequence, len: Int): android.widget.Toast =
        android.widget.Toast.makeText(ctx, Lang.tr(text.toString()), len)
}

/** Widżet z układu [layout]; stałe napisy (w XML po polsku) od razu w wybranym języku. */
fun langViews(ctx: android.content.Context, layout: Int): android.widget.RemoteViews {
    val v = android.widget.RemoteViews(ctx.packageName, layout)
    if (Lang.en) WIDGET_TEXTS[layout]?.forEach { (id, text) -> v.setTextViewText(id, Lang.tr(text)) }
    return v
}

private val WIDGET_TEXTS: Map<Int, List<Pair<Int, String>>> = mapOf(
    R.layout.widget_car to listOf(R.id.w_title to "MOJE AUTO", R.id.w_nav_t to "Prowadź do auta"),
    R.layout.widget_status to listOf(R.id.s_head to "STAN AUTA", R.id.s_odo_l to "Przebieg", R.id.s_bat_l to "Akumulator", R.id.s_svc_l to "Serwis", R.id.s_wx_l to "Pogoda przy aucie"),
    R.layout.widget_drive to listOf(R.id.d_head to "JAZDA", R.id.d_day_l to "Dziś", R.id.d_week_l to "Tydzień", R.id.d_month_l to "Miesiąc"),
    R.layout.widget_shortcuts to listOf(R.id.x_walk_t to "Do auta", R.id.x_save_t to "Zapisz tu", R.id.x_route_t to "Trasy", R.id.x_car_t to "Auto"),
    R.layout.widget_work to listOf(R.id.k_head to "PRACA"),
    R.layout.widget_range to listOf(R.id.r_head to "ZASIĘG"),
    R.layout.widget_fuel to listOf(R.id.f_head to "CENY PALIW · MAKS."),
)
