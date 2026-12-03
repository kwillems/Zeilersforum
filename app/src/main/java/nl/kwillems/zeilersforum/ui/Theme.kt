package nl.kwillems.zeilersforum.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import nl.kwillems.zeilersforum.data.AppStyle
import nl.kwillems.zeilersforum.data.ThemeMode

/** Limoengeel accent van "Lime" (tegels, nieuw-labels, gekozen tabblad); in licht en donker gelijk. */
val Volt = Color(0xFFD4F53C)
val OnVolt = Color(0xFF111111)

/*
 * Huisstijl van zeilersforum.nl: blauw #5388B4 in de kopbalken en titels (met wit erop), grijs #737373
 * voor de tabbladen, donkergrijze tekst op wit, en lichtgeel voor vastgezette onderwerpen.
 * Voor knoppen en kleine tekst het iets donkerdere blauw van de links op de site (#457296), dat beter
 * leesbaar is. In het donkere thema hetzelfde blauw iets gedempt op een rustige donkergrijze achtergrond.
 */
private val Light = lightColorScheme(
    primary = Color(0xFF457296),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4F0),
    onPrimaryContainer = Color(0xFF173A56),
    secondary = Color(0xFF5388B4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1ECF5),
    onSecondaryContainer = Color(0xFF173A56),
    tertiary = Color(0xFF737373),
    background = Color(0xFFF2F5F8),
    surface = Color(0xFFF2F5F8),
    onSurface = Color(0xFF2B2B2B),
    onSurfaceVariant = Color(0xFF555555),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF7F9FB),
    surfaceContainerHigh = Color(0xFFEAEFF4),
    surfaceContainerHighest = Color(0xFFE1E8EF),
    outline = Color(0xFF8A8F94),
    outlineVariant = Color(0xFFD9DFE5),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9CBEA),
    onPrimary = Color(0xFF0E2E47),
    primaryContainer = Color(0xFF3F6E96),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF8DB6DA),
    onSecondary = Color(0xFF0E2E47),
    secondaryContainer = Color(0xFF34597A),
    onSecondaryContainer = Color(0xFFE1ECF5),
    tertiary = Color(0xFFB0B0B0),
    background = Color(0xFF16191C),
    surface = Color(0xFF16191C),
    onSurface = Color(0xFFD0D4D8),
    onSurfaceVariant = Color(0xFF959BA1),
    surfaceContainerLowest = Color(0xFF1D2125),
    surfaceContainerLow = Color(0xFF1D2125),
    surfaceContainer = Color(0xFF22272B),
    surfaceContainerHigh = Color(0xFF2A2F34),
    surfaceContainerHighest = Color(0xFF343A40),
    outlineVariant = Color(0xFF2B3035),
)

/*
 * Stijl "Clean": zoals de app tot en met 3.0.16 was. Rustig en kaal, met alleen een blauw accent dat is
 * afgeleid van het logo, in kleine dingen (categorie, knoppen, badges).
 */
private val CleanLight = lightColorScheme(
    primary = Color(0xFF2F5F98),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E3FF),
    onPrimaryContainer = Color(0xFF001B3C),
    secondary = Color(0xFF00658E),
    secondaryContainer = Color(0xFFC6E7FF),
    tertiary = Color(0xFF6B5778),
    surface = Color(0xFFF9F9FF),
    surfaceContainer = Color(0xFFEDEDF4),
)

private val CleanDark = darkColorScheme(
    primary = Color(0xFFA7C8FF),
    onPrimary = Color(0xFF003061),
    primaryContainer = Color(0xFF13467F),
    onPrimaryContainer = Color(0xFFD5E3FF),
    secondary = Color(0xFF82CFFF),
    secondaryContainer = Color(0xFF004C6C),
    tertiary = Color(0xFFD7BEE4),
    surface = Color(0xFF111318),
    surfaceContainer = Color(0xFF1D2024),
)

/*
 * Stijl "Lime": warm gebroken wit of diep zwart, inktzwart voor knoppen en limoengeel (Volt) als
 * enige felle accent.
 */
private val LimeLight = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color.White,
    primaryContainer = Volt,
    onPrimaryContainer = OnVolt,
    secondary = Color(0xFF3A3A3A),
    secondaryContainer = Color(0xFFE3E1DA),
    onSecondaryContainer = Color(0xFF111111),
    tertiary = Color(0xFF6B6B6B),
    background = Color(0xFFEFEEEA),
    surface = Color(0xFFEFEEEA),
    onSurface = Color(0xFF111111),
    onSurfaceVariant = Color(0xFF6B6B6B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF6F5F2),
    surfaceContainerHigh = Color(0xFFE3E1DA),
    surfaceContainerHighest = Color(0xFFDAD8D0),
    outline = Color(0xFF8E8E8E),
    outlineVariant = Color(0xFFE4E2DC),
)

private val LimeDark = darkColorScheme(
    primary = Volt,
    onPrimary = OnVolt,
    primaryContainer = Volt,
    onPrimaryContainer = OnVolt,
    secondary = Color(0xFFBDBDBD),
    secondaryContainer = Color(0xFF1F1F1F),
    onSecondaryContainer = Color(0xFFF2F2F2),
    tertiary = Color(0xFF8A8A8A),
    background = Color(0xFF0A0A0A),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF8A8A8A),
    surfaceContainerLowest = Color(0xFF161616),
    surfaceContainerLow = Color(0xFF161616),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1F1F1F),
    surfaceContainerHighest = Color(0xFF2A2A2A),
    outline = Color(0xFF6E6E6E),
    outlineVariant = Color(0xFF242424),
)

/** Kleuren van de forumhuisstijl die niet in het Material-kleurenschema passen. */
@Immutable
data class ZfColors(
    /** Kopbalken (blauw van de site) en wat erop staat. */
    val bar: Color,
    val onBar: Color,
    /** Grijze balkjes, zoals de tabbladen van de site ("Recente discussies"). */
    val tab: Color,
    val onTab: Color,
    /** Titels van onderwerpen. */
    val title: Color,
    /** Achtergrond van vastgezette onderwerpen (lichtgeel op de site). */
    val sticky: Color,
    /** Het grote aantal reacties links in de lijst. */
    val count: Color,
    /** Gekozen stijl; bepaalt ook de opbouw van lijsten en kopbalken. */
    val style: AppStyle = AppStyle.CLASSIC,
) {
    /** Huisstijl van de site: blauwe kopbalk, grijze kopjes, doorlopende lijst. */
    val classic: Boolean get() = style == AppStyle.CLASSIC
    val lime: Boolean get() = style == AppStyle.LIME
}

/** Kleuren voor "Clean" en "Lime": alles uit het Material-schema, kopbalk in de achtergrondkleur. */
private fun plainZf(scheme: androidx.compose.material3.ColorScheme, style: AppStyle) = ZfColors(
    bar = scheme.surface, onBar = scheme.onSurface,
    tab = Color.Transparent, onTab = scheme.primary,
    title = scheme.onSurface,
    sticky = scheme.surfaceContainerLow,
    count = scheme.onSurfaceVariant,
    style = style,
)

private val LightZf = ZfColors(
    bar = Color(0xFF5388B4), onBar = Color.White,
    tab = Color(0xFF737373), onTab = Color.White,
    title = Color(0xFF457296),
    sticky = Color(0xFFFFFFCC),
    count = Color(0xFF999999),
)

private val DarkZf = ZfColors(
    bar = Color(0xFF3F6E96), onBar = Color.White,
    tab = Color(0xFF555B60), onTab = Color(0xFFF0F0F0),
    title = Color(0xFFA9CBEA),
    sticky = Color(0xFF3A3020),
    count = Color(0xFF959BA1),
)

val LocalZfColors = staticCompositionLocalOf { LightZf }

/** Kleuren van de huisstijl in het huidige thema. */
val zf: ZfColors @Composable get() = LocalZfColors.current

/** Blauwe kopbalk met witte titel en knoppen, zoals de kop van de website. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun zfTopBarColors(): TopAppBarColors = if (!zf.classic) TopAppBarDefaults.topAppBarColors() else TopAppBarDefaults.topAppBarColors(
    containerColor = zf.bar,
    scrolledContainerColor = zf.bar,
    titleContentColor = zf.onBar,
    navigationIconContentColor = zf.onBar,
    actionIconContentColor = zf.onBar,
)

@Composable
fun ZfTheme(themeMode: ThemeMode, dynamicColor: Boolean, style: AppStyle = AppStyle.CLASSIC, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val ctx = LocalContext.current
    val scheme = when {
        // Kleuren van je achtergrond (Material You) alleen bij Clean; Classic en Lime houden hun eigen kleuren.
        dynamicColor && style == AppStyle.CLEAN && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        style == AppStyle.CLEAN -> if (dark) CleanDark else CleanLight
        style == AppStyle.LIME -> if (dark) LimeDark else LimeLight
        dark -> Dark
        else -> Light
    }
    val classic = style == AppStyle.CLASSIC
    // Pictogrammen in de statusbalk: wit boven de blauwe kopbalk, anders passend bij licht of donker.
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !classic && !dark
    }
    CompositionLocalProvider(LocalZfColors provides if (!classic) plainZf(scheme, style) else if (dark) DarkZf else LightZf) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
