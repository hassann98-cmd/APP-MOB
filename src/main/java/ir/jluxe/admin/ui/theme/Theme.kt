package ir.jluxe.admin.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.jluxe.admin.R

// ============================
// فونت ایران یکان
// ============================
val IranYekan = FontFamily(
    Font(R.font.iranyekan_mobile_regular, FontWeight.Normal),
    Font(R.font.iranyekan_mobile_medium, FontWeight.Medium),
    Font(R.font.iranyekan_mobile_bold, FontWeight.Bold),
    Font(R.font.iranyekan_mobile_extra_bold, FontWeight.ExtraBold)
)

// ============================
// رنگ‌های اصلی
// ============================
// نسخه‌ی قبلی رنگ اصلی (قرمز اشباع‌شده‌ی #EF394E به سبک دیجی‌کالا) خیلی تند/خسته‌کننده بود.
// این نسخه یک پالت روشن‌تر، ملایم‌تر و شادتر (الهام از پالت‌های مدرن مثل Tailwind/shadcn) داره
// که همچنان تو خانواده‌ی صورتی/قرمز (هویت برند) می‌مونه ولی اشباع کمتر و contrast بهتری داره.
object JLuxeColors {

    // Primary - Luxury Blue
    // قبلاً #2563EB (Tailwind blue-600) بود - طبق درخواست کاربر برای رنگ‌های «زنده‌تر»،
    // به یک آبی-بنفشیِ پرانرژی‌تر (indigo، اشباع بیشتر) تغییر کرد که هم رو بک‌گراند روشن هم
    // رو تیره بهتر دیده می‌شه.
    val Primary = Color(0xFF3B4FE0)
    val PrimaryVariant = Color(0xFF2C3BC7)
    val PrimaryLight = Color(0xFF7C8CFF)
    val PrimaryContainer = Color(0xFFDEE1FF)


    // Secondary - Modern Teal
    // قبلاً #14B8A6 بود - کمی عمیق‌تر/پرانرژی‌تر شد تا کنار Primary جدید کم‌رنگ به‌نظر نرسه.
    val Secondary = Color(0xFF00A896)
    val SecondaryVariant = Color(0xFF00786C)
    val SecondaryContainer = Color(0xFFB3F5EA)


    // Background & Surface
    // قبلاً #F8FAFC (خاکستری-آبیِ کاملاً خنثی) بود - یه ته‌رنگ خیلی ملایم از Primary گرفت تا
    // کل اپ یکدست‌تر و «زنده‌تر» به‌نظر برسه، نه فقط یه بک‌گراند خاکستری عمومی.
    val Background = Color(0xFFF3F4FD)
    val BackgroundDark = Color(0xFF0F172A)

    val Surface = Color(0xFFFFFFFF)
    val SurfaceDark = Color(0xFF1E293B)

    val SurfaceVariant = Color(0xFFECEEFB)


    // Text
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val TextTertiary = Color(0xFF94A3B8)

    val TextOnPrimary = Color.White



    // Status Colors

    val Success = Color(0xFF10B981)
    val SuccessContainer = Color(0xFFD1FAE5)

    val Warning = Color(0xFFF59E0B)
    val WarningContainer = Color(0xFFFEF3C7)

    val Error = Color(0xFFEF4444)
    val Danger = Error
    val DangerContainer = Color(0xFFFEE2E2)

    val Info = Color(0xFF3B82F6)
    val InfoContainer = Color(0xFFDBEAFE)



    // Neutral Slate

    val Gray50 = Color(0xFFF8FAFC)
    val Gray100 = Color(0xFFF1F5F9)
    val Gray200 = Color(0xFFE2E8F0)
    val Gray300 = Color(0xFFCBD5E1)
    val Gray400 = Color(0xFF94A3B8)
    val Gray500 = Color(0xFF64748B)
    val Gray600 = Color(0xFF475569)
    val Gray700 = Color(0xFF334155)
    val Gray800 = Color(0xFF1E293B)
    val Gray900 = Color(0xFF0F172A)



    // Gradients

    val PrimaryGradient = Brush.horizontalGradient(
        colors = listOf(
            Primary,
            Color(0xFF06B6D4)
        )
    )


    val SuccessGradient = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF34D399),
            Color(0xFF10B981)
        )
    )


    val DangerGradient = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFFB7185),
            Color(0xFFEF4444)
        )
    )



    // Card & Border

    val CardBorder = Color(0xFFE2E8F0)

    val Divider = Color(0xFFE5E7EB)

    val Overlay = Color(0x66000000)



    // Glass UI

    val GlassSurface = Color(0xF5FFFFFF)

    val GlassBorder = Color(0x66FFFFFF)



    // Special

    val Gold = Color(0xFFF59E0B)

    val Premium = Color(0xFF8B5CF6)

    val Discount = Color(0xFFEC4899)
}

// ============================
// Light Theme ColorScheme
// ============================
private val LightColorScheme = lightColorScheme(

    // Primary - Charcoal Luxury
    primary = JLuxeColors.Primary,
    onPrimary = JLuxeColors.TextOnPrimary,

    primaryContainer = JLuxeColors.PrimaryContainer,
    onPrimaryContainer = JLuxeColors.TextPrimary,


    // Secondary - Champagne Gold
    secondary = JLuxeColors.Secondary,
    onSecondary = Color.White,

    secondaryContainer = JLuxeColors.SecondaryContainer,
    onSecondaryContainer = JLuxeColors.TextPrimary,


    // Tertiary - Premium Accent
    tertiary = JLuxeColors.Premium,
    onTertiary = Color.White,

    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF4C1D95),



    // Background
    background = JLuxeColors.Background,
    onBackground = JLuxeColors.TextPrimary,


    // Cards / Surfaces
    surface = JLuxeColors.Surface,
    onSurface = JLuxeColors.TextPrimary,

    surfaceVariant = JLuxeColors.SurfaceVariant,
    onSurfaceVariant = JLuxeColors.TextSecondary,



    // Error
    error = JLuxeColors.Error,
    onError = Color.White,

    errorContainer = JLuxeColors.DangerContainer,
    onErrorContainer = Color(0xFF991B1B),



    // Borders
    outline = JLuxeColors.CardBorder,

    outlineVariant = JLuxeColors.Divider,



    // Overlay
    scrim = JLuxeColors.Overlay,



    // Dark elements inside dialogs/cards
    inverseSurface = JLuxeColors.Gray900,

    inverseOnSurface = Color.White,

    inversePrimary = JLuxeColors.Secondary,



    // Important:
    // Material components مثل Button / FAB / TopAppBar
    // از این Tint استفاده می‌کنند
    surfaceTint = JLuxeColors.Secondary
)

// ============================
// Dark Theme ColorScheme
// ============================
private val DarkColorScheme = darkColorScheme(
    primary = JLuxeColors.PrimaryLight,
    onPrimary = JLuxeColors.Gray900,
    primaryContainer = Color(0xFF7A1F3D),
    onPrimaryContainer = Color(0xFFFFD6E0),

    secondary = JLuxeColors.Secondary,
    onSecondary = JLuxeColors.Gray900,
    secondaryContainer = Color(0xFF0F3D2A),
    onSecondaryContainer = Color(0xFFC8F5DE),
    
    background = JLuxeColors.BackgroundDark,
    onBackground = Color(0xFFE0E0E0),
    
    surface = JLuxeColors.SurfaceDark,
    onSurface = Color(0xFFE0E0E0),
    surfaceVariant = Color(0xFF2C2C2C),
    onSurfaceVariant = Color(0xFFBDBDBD),
    
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    
    outline = Color(0xFF424242),
    outlineVariant = Color(0xFF333333)
)

// ============================
// Typography (فونت ایران یکان)
// ============================
val JLuxeTypography = Typography(
    // Display
    displayLarge = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp
    ),
    displayMedium = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Bold,
        fontSize = 45.sp,
        lineHeight = 52.sp
    ),
    displaySmall = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp
    ),
    
    // Headline
    headlineLarge = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    
    // Title
    titleLarge = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    
    // Body
    bodyLarge = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    
    // Label
    labelLarge = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = IranYekan,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

// ============================
// Shapes (گوشه‌های گرد مدرن)
// ============================
// طبق مرجع (کارت‌های خیلی گردتر از حالت پیش‌فرض متریال) کمی بزرگ‌تر شدن - JLuxeCard از
// medium استفاده می‌کنه، پس این تغییر رو کل کارت‌های اپ اثر می‌ذاره.
val JLuxeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

// ============================
// Elevation (مقیاس Tonal Elevation متریال ۳)
// ============================
/**
 * قبلاً مقادیر elevation به‌صورت dp خام و پراکنده (2.dp، 3.dp، ...) توی
 * PrettyComponents.kt و صفحات مختلف تکرار می‌شد. این آبجکت همون مقیاس رو
 * یک‌جا و اسم‌دار نگه می‌داره تا همه‌جا از یک منبع خونده بشه.
 */
object JLuxeElevation {
    val Level0 = 0.dp
    val Level1 = 1.dp
    val Level2 = 3.dp
    val Level3 = 6.dp
    val Level4 = 8.dp
    val Level5 = 12.dp
}

// ============================
// Theme Composable
// ============================
@Composable
fun JLuxeAdminTheme(
    // این اپ فقط برای تم روشن طراحی شده (کارت‌ها/رنگ‌ها برای دارک‌مود تست نشدن)؛
    // قبلاً از isSystemInDarkTheme() پیروی می‌کرد و روی گوشی‌های دارک‌مود، Surface با
    // tonalElevation رنگ Primary صورتی رو با پس‌زمینه‌ی تیره قاطی می‌کرد و کارت‌ها
    // قهوه‌ای/زرشکی به نظر می‌رسیدن. الان صرفاً همیشه تم روشنه، مگر صراحتاً darkTheme=true بدی.
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JLuxeTypography,
        shapes = JLuxeShapes
    ) {
        // این اپ فقط فارسی/RTL هست؛ به‌جای وابستگی ضمنی به locale سیستم،
        // جهت چیدمان رو صریحاً Rtl می‌کنیم تا حتی اگه زبان سیستم انگلیسی
        // باشه، رابط کاربری درست (راست‌به‌چپ) رندر بشه.
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            content = content
        )
    }
}
