package ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Shapes
import androidx.compose.material.Typography
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import biblebible.composeapp.generated.resources.Courgette_Regular
import biblebible.composeapp.generated.resources.Kalam_Regular
import biblebible.composeapp.generated.resources.Res
import biblebible.composeapp.generated.resources.nunito_bold
import biblebible.composeapp.generated.resources.nunito_regular
import biblebible.composeapp.generated.resources.nunito_semibold
import data.appPrefs.AppThemeMode
import data.bible.BibleState
import data.config.CloudSessionManager
import org.jetbrains.compose.resources.Font

@Immutable
internal data class BibleColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val screenBgAlt: Color,
    val topBarBg: Color,
    val topBarSubBg: Color,
    val sheetBg: Color,
    val cardBg: Color,
    val cardBgElevated: Color,
    val paneHeaderBg: Color,
    val dividerBg: Color,
    val inputBg: Color,
    val dialogBg: Color,
    val menuBg: Color,
    val scrim: Color,
    val onBackground: Color,
    val onSurface: Color,
    val onSurfaceSoft: Color,
    val onSurfaceMuted: Color,
    val onTopBar: Color,
    val onTopBarSoft: Color,
    val onTopBarMuted: Color,
    val onAccent: Color,
    val gold: Color,
    val goldSoft: Color,
    val goldBorder: Color,
    val goldTrack: Color,
    val coral: Color,
    val coralSoft: Color,
    val mint: Color,
    val onMint: Color,
    val mintBgSubtle: Color,
    val mintBorder: Color,
    val chipBg: Color,
    val chipBgStrong: Color,
    val chipBorder: Color,
    val borderSubtle: Color,
    val dividerLine: Color,
    val separator: Color,
    val inactiveTrack: Color,
    val unselectedThumb: Color,
    val shimmerBase: Color,
    val shimmerHighlight: Color,
    val bookTileBase: Color,
    val bookTileShade: Color,
    val bookTileBorder: Color,
    val votdBrushStart: Color,
    val votdBrushMid: Color,
    val votdBrushEnd: Color,
    val aiCardStart: Color,
    val aiCardMid: Color,
    val aiCardEnd: Color,
    val shortsCardStart: Color,
    val shortsCardMid: Color,
    val shortsCardEnd: Color,
    val plansCardStart: Color,
    val plansCardMid: Color,
    val plansCardEnd: Color,
    val arrowTrackBg: Color,
    val planDoneBg: Color,
)

internal val DarkBibleColors = BibleColors(
    isDark = true,
    background = Color(0xFF2C3E50),
    surface = Color(0xFF2C3E50),
    screenBgAlt = Color(0xFF1A293B),
    topBarBg = Color(0xFF3A5F8F),
    topBarSubBg = Color(0xFF304F78),
    sheetBg = Color(0xFF10192B),
    cardBg = Color(0xFF0B111C),
    cardBgElevated = Color(0xFF19304F),
    paneHeaderBg = Color(0xFF141F32),
    dividerBg = Color(0xFF18253A),
    inputBg = Color(0xFF17293D),
    dialogBg = Color(0xFF132238),
    menuBg = Color(0xFF15243A),
    scrim = Color(0x99050B14),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceSoft = Color(0xFFE2E8F0),
    onSurfaceMuted = Color(0xFFCBD5E1),
    onTopBar = Color(0xFFFFFFFF),
    onTopBarSoft = Color(0xCCF1F5F9),
    onTopBarMuted = Color(0x99F1F5F9),
    onAccent = Color(0xFF09111E),
    gold = Color(0xFFFBD38D),
    goldSoft = Color(0x28FBD38D),
    goldBorder = Color(0x66FBD38D),
    goldTrack = Color(0x44FBD38D),
    coral = Color(0xFFF48B8B),
    coralSoft = Color(0x26F48B8B),
    mint = Color(0xFF34D399),
    onMint = Color(0xFF06281E),
    mintBgSubtle = Color(0x38458C6E),
    mintBorder = Color(0x736EE7B7),
    chipBg = Color(0x14FFFFFF),
    chipBgStrong = Color(0x24FFFFFF),
    chipBorder = Color(0x33FFFFFF),
    borderSubtle = Color(0x22FFFFFF),
    dividerLine = Color(0x33FFFFFF),
    separator = Color(0x2EFFFFFF),
    inactiveTrack = Color(0x33FFFFFF),
    unselectedThumb = Color(0xFFCBD5E1),
    shimmerBase = Color(0x14FFFFFF),
    shimmerHighlight = Color(0x36FFFFFF),
    bookTileBase = Color(0xFF1A2838),
    bookTileShade = Color(0x1809111E),
    bookTileBorder = Color(0x36FFFFFF),
    votdBrushStart = Color(0xFF19304F),
    votdBrushMid = Color(0xFF24426B),
    votdBrushEnd = Color(0xFF2F5380),
    aiCardStart = Color(0xFF19304F),
    aiCardMid = Color(0xFF1E3859),
    aiCardEnd = Color(0xFF162942),
    shortsCardStart = Color(0xFF1E3A5F),
    shortsCardMid = Color(0xFF2B4C7E),
    shortsCardEnd = Color(0xFF3A5F8F),
    plansCardStart = Color(0xFF173347),
    plansCardMid = Color(0xFF214A5E),
    plansCardEnd = Color(0xFF2C6073),
    arrowTrackBg = Color(0xFF0F233D),
    planDoneBg = Color(0x38458C6E),
)

// Option A: Soft Linen Warm Light tokens (#EFEAE0 top bar / #F4EFE6 reader background).
// WCAG 2.1 contrast verified: ink 13.57x, muted 5.98x, gold 5.80x on bg / 5.55x on top bar, coral 6.21x.
internal val WarmLightBibleColors = BibleColors(
    isDark = false,
    background = Color(0xFFF4EFE6),
    surface = Color(0xFFF0EBE1),
    screenBgAlt = Color(0xFFECE6DA),
    topBarBg = Color(0xFFEFEAE0),
    topBarSubBg = Color(0xFFE7E0D3),
    sheetBg = Color(0xFFF0EBE1),
    cardBg = Color(0xFFEAE3D5),
    cardBgElevated = Color(0xFFE8E0D1),
    paneHeaderBg = Color(0xFFE4DCCD),
    dividerBg = Color(0xFFDCD2C0),
    inputBg = Color(0xFFF6F2EA),
    dialogBg = Color(0xFFF4EFE6),
    menuBg = Color(0xFFF0EBE1),
    scrim = Color(0x611E1A14),
    onBackground = Color(0xFF222428),
    onSurface = Color(0xFF222428),
    onSurfaceSoft = Color(0xFF3F444D),
    onSurfaceMuted = Color(0xFF555B64),
    onTopBar = Color(0xFF222428),
    onTopBarSoft = Color(0xFF3F444D),
    onTopBarMuted = Color(0xFF555B64),
    onAccent = Color(0xFFFFFFFF),
    gold = Color(0xFF825206),
    goldSoft = Color(0x21825206),
    goldBorder = Color(0x6E825206),
    goldTrack = Color(0x44825206),
    coral = Color(0xFFA32C2C),
    coralSoft = Color(0x1FA32C2C),
    mint = Color(0xFF0E7457),
    onMint = Color(0xFFFFFFFF),
    mintBgSubtle = Color(0x1F0E7457),
    mintBorder = Color(0x660E7457),
    chipBg = Color(0x10222428),
    chipBgStrong = Color(0x1A222428),
    chipBorder = Color(0x30222428),
    borderSubtle = Color(0x22222428),
    dividerLine = Color(0x26222428),
    separator = Color(0x24222428),
    inactiveTrack = Color(0x29222428),
    unselectedThumb = Color(0xFF64748B),
    shimmerBase = Color(0x14222428),
    shimmerHighlight = Color(0x2B825206),
    bookTileBase = Color(0xFF2B3A4A),
    bookTileShade = Color(0x2209111E),
    bookTileBorder = Color(0x331E242C),
    votdBrushStart = Color(0xFFEDE6D8),
    votdBrushMid = Color(0xFFE7DEC9),
    votdBrushEnd = Color(0xFFE1D6BE),
    aiCardStart = Color(0xFFF1ECE1),
    aiCardMid = Color(0xFFECE5D7),
    aiCardEnd = Color(0xFFE6DEC9),
    shortsCardStart = Color(0xFFE5EAEF),
    shortsCardMid = Color(0xFFDCE3EC),
    shortsCardEnd = Color(0xFFD3DCE8),
    plansCardStart = Color(0xFFE3ECEB),
    plansCardMid = Color(0xFFD9E6E4),
    plansCardEnd = Color(0xFFCFE0DD),
    arrowTrackBg = Color(0xFFDCD2C0),
    planDoneBg = Color(0x220E7457),
)

internal val LocalBibleColors = staticCompositionLocalOf { DarkBibleColors }

internal object BibleTheme {
    val colors: BibleColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBibleColors.current
}

@Composable
internal fun BibleBibleTheme(
    themeMode: AppThemeMode = BibleState.themeMode,
    content: @Composable () -> Unit,
) {
    val effectiveMode = if (CloudSessionManager.warmLightThemeEnabled) themeMode else AppThemeMode.DARK
    val useDark = when (effectiveMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }
    val bibleColors = if (useDark) DarkBibleColors else WarmLightBibleColors
    val colorPalette = if (useDark) DarkColorPalette else LightColorPalette

    CompositionLocalProvider(LocalBibleColors provides bibleColors) {
        MaterialTheme(
            colors = colorPalette,
            typography = getTypography(textColor = bibleColors.onBackground),
            shapes = Shapes,
            content = content,
        )
    }
}

private val LightColorPalette = lightColors(
    primary = Color(0xFFEFEAE0),
    primaryVariant = Color(0xFFE4DCCD),
    secondary = Color(0xFF825206),
    background = Color(0xFFF4EFE6),
    surface = Color(0xFFF0EBE1),
    onPrimary = Color(0xFF222428),
    onSecondary = Color(0xFFFFFFFF),
    onBackground = Color(0xFF222428),
    onSurface = Color(0xFF222428),
)

private val DarkColorPalette = darkColors(
    primary = Color(0xFF3A5F8F),
    primaryVariant = Color(0xFF8A9BB3),
    secondary = Color(0xFF3A5F8F),
    background = Color(0xFF2C3E50),
    surface = Color(0xFF2C3E50),
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
)

private val Shapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
internal fun getTypography(textColor: Color = Color.White): Typography {
    val nunitoRegular = FontFamily(
        Font(Res.font.nunito_regular, FontWeight.Normal, FontStyle.Normal),
    )
    val nunitoSemiBold = FontFamily(
        Font(Res.font.nunito_semibold, FontWeight.Normal, FontStyle.Normal),
    )
    val nunitoBold = FontFamily(
        Font(Res.font.nunito_bold, FontWeight.Normal, FontStyle.Normal),
    )
    val kalam = FontFamily(
        Font(Res.font.Kalam_Regular, FontWeight.Normal, FontStyle.Normal),
    )
    val courgette = FontFamily(
        Font(Res.font.Courgette_Regular, FontWeight.Normal, FontStyle.Normal),
    )
    return Typography(
        h1 = TextStyle(
            fontFamily = kalam,
            fontWeight = FontWeight.Normal,
            fontSize = 24.sp,
            color = textColor,
        ),
        h2 = TextStyle(
            fontFamily = courgette,
            fontWeight = FontWeight.Normal,
            fontSize = 24.sp,
            color = textColor,
        ),
        h3 = TextStyle(
            fontFamily = nunitoBold,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor,
        ),
        h4 = TextStyle(
            fontFamily = nunitoBold,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = textColor,
        ),
        h5 = TextStyle(
            fontFamily = nunitoBold,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = textColor,
        ),
        h6 = TextStyle(
            fontFamily = nunitoSemiBold,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = textColor,
        ),
        subtitle1 = TextStyle(
            fontFamily = nunitoSemiBold,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            color = textColor,
        ),
        subtitle2 = TextStyle(
            fontFamily = nunitoRegular,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            color = textColor,
        ),
        body1 = TextStyle(
            fontFamily = nunitoRegular,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            color = textColor,
        ),
        body2 = TextStyle(
            fontFamily = nunitoRegular,
            fontSize = 10.sp,
            color = textColor,
        ),
        button = TextStyle(
            fontFamily = nunitoRegular,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            color = textColor,
        ),
        caption = TextStyle(
            fontFamily = nunitoRegular,
            fontWeight = FontWeight.Normal,
            fontSize = 8.sp,
            color = textColor,
        ),
        overline = TextStyle(
            fontFamily = nunitoRegular,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            color = textColor,
        ),
    )
}
