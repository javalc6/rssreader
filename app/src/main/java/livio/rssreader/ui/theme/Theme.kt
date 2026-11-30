package livio.rssreader.ui.theme

import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import livio.rssreader.RSSReader
import livio.rssreader.RSSReader.Companion.PREF_THEME
import livio.rssreader.SelectColors.get_theme_idx
import tools.ColorBase

val PrimaryIndigo = Color(0xFF3F51B5)
val PrimaryDarkLight = Color(0xFF303F9F)
val PrimaryDarkTheme = Color(0xFF9FA8DA)
val Gray80 = Color(0xFF333333)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryIndigo,
    onPrimary = Color.White,
    primaryContainer = PrimaryDarkLight,
    onPrimaryContainer = Color.White,
    tertiary = PrimaryIndigo,
    background = Color(0xFFF5F5F5),
    onBackground = Gray80,
    surface = Color.White,
    onSurface = Gray80,
)

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryIndigo, // Action bar and FAB keep #3F51B5
    onPrimary = Color.White,
    primaryContainer = PrimaryDarkLight,
    onPrimaryContainer = Color.White,
    tertiary = PrimaryDarkTheme, // Readable light indigo for preference category headers
    background = Color(0xFF121212),
    onBackground = Color.White,
    surface = Color(0xFF1E1E1E),
    onSurface = Color.White,
)

@Composable
fun RSSReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}

fun isDarkTheme(prefs: SharedPreferences, resources: Resources): Boolean {
    if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) && prefs.getBoolean(
            RSSReader.PREF_THEME_AUTO,
            true
        )) {
        val nightModeFlags =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightModeFlags == Configuration.UI_MODE_NIGHT_YES
    } else {
        val themeIdx: Int = get_theme_idx(prefs, resources)
        val background = ColorBase.preset_colors[themeIdx][0]
        return ColorBase.isDarkColor(background)
    }
}

fun setNightMode(prefs: SharedPreferences): Boolean {
    val nightMode: Int
    if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) && prefs.getBoolean(
            RSSReader.PREF_THEME_AUTO,
            true
        )
    ) nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    else {
        val theme: String = prefs.getString(PREF_THEME, "light")!!
        if (ColorBase.is_dark_theme(theme)) nightMode = AppCompatDelegate.MODE_NIGHT_YES
        else if (Build.VERSION.SDK_INT_FULL <= Build.VERSION_CODES_FULL.BAKLAVA) nightMode =
            AppCompatDelegate.MODE_NIGHT_NO
        else return false
    }
    if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
        AppCompatDelegate.setDefaultNightMode(nightMode)
        return true
    } else return false
}
