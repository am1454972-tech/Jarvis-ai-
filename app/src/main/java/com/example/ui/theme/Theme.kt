package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AgentPersona(
    val id: String,
    val displayName: String,
    val codeName: String,
    val tagline: String
) {
    JARVIS(
        id = "jarvis",
        displayName = "JARVIS",
        codeName = "J.A.R.V.I.S. // MK-VII",
        tagline = "Precision Autonomous Operations"
    ),
    VILLAIN(
        id = "villain",
        displayName = "VILLAIN",
        codeName = "V.I.L.L.A.I.N. // OVERLORD",
        tagline = "Strategic Analytical Command"
    )
}

data class TacticalExtras(
    val subtleBorder: Color,
    val glowPrimary: Color,
    val surfaceDeep: Color,
    val isVillain: Boolean
)

val LocalTacticalExtras = staticCompositionLocalOf {
    TacticalExtras(
        subtleBorder = BorderCyanSubtle,
        glowPrimary = JarvisPrimary.copy(alpha = 0.22f),
        surfaceDeep = ObsidianVoid,
        isVillain = false
    )
}

private val JarvisColorScheme = darkColorScheme(
    primary = JarvisPrimary,
    onPrimary = JarvisOnPrimary,
    primaryContainer = JarvisPrimaryContainer,
    onPrimaryContainer = JarvisOnPrimaryContainer,
    secondary = JarvisSecondary,
    onSecondary = JarvisOnSecondary,
    secondaryContainer = JarvisSecondaryContainer,
    onSecondaryContainer = JarvisOnSecondaryContainer,
    tertiary = JarvisTertiary,
    onTertiary = Color(0xFF002116),
    background = ObsidianVoid,
    onBackground = TextPrimaryDark,
    surface = CarbonSlate,
    onSurface = TextPrimaryDark,
    surfaceVariant = ElevatedGraphite,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = Color(0xFF070C14),
    surfaceContainer = CarbonSlate,
    surfaceContainerHigh = ElevatedGraphite,
    surfaceContainerHighest = GraphiteHighlight,
    outline = BorderCyanSubtle,
    outlineVariant = Color(0xFF142436),
    error = StatusDanger,
    onError = Color(0xFF2E0004)
)

private val VillainColorScheme = darkColorScheme(
    primary = VillainPrimary,
    onPrimary = VillainOnPrimary,
    primaryContainer = VillainPrimaryContainer,
    onPrimaryContainer = VillainOnPrimaryContainer,
    secondary = VillainSecondary,
    onSecondary = VillainOnSecondary,
    secondaryContainer = VillainSecondaryContainer,
    onSecondaryContainer = VillainOnSecondaryContainer,
    tertiary = VillainTertiary,
    onTertiary = Color(0xFF2A0033),
    background = VillainVoid,
    onBackground = VillainTextPrimary,
    surface = VillainCarbon,
    onSurface = VillainTextPrimary,
    surfaceVariant = VillainElevated,
    onSurfaceVariant = VillainTextSecondary,
    surfaceContainerLowest = VillainVoid,
    surfaceContainerLow = Color(0xFF0D0509),
    surfaceContainer = VillainCarbon,
    surfaceContainerHigh = VillainElevated,
    surfaceContainerHighest = VillainHighlight,
    outline = BorderCrimsonSubtle,
    outlineVariant = Color(0xFF2D121D),
    error = Color(0xFFFF4D6D),
    onError = Color(0xFF33000B)
)

private val JarvisShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JarvisVillainTheme(
    persona: AgentPersona = AgentPersona.JARVIS,
    content: @Composable () -> Unit
) {
    val colorScheme = when (persona) {
        AgentPersona.JARVIS -> JarvisColorScheme
        AgentPersona.VILLAIN -> VillainColorScheme
    }
    val extras = when (persona) {
        AgentPersona.JARVIS -> TacticalExtras(
            subtleBorder = BorderCyanSubtle,
            glowPrimary = JarvisPrimary.copy(alpha = 0.24f),
            surfaceDeep = ObsidianVoid,
            isVillain = false
        )
        AgentPersona.VILLAIN -> TacticalExtras(
            subtleBorder = BorderCrimsonSubtle,
            glowPrimary = VillainPrimary.copy(alpha = 0.24f),
            surfaceDeep = VillainVoid,
            isVillain = true
        )
    }

    CompositionLocalProvider(LocalTacticalExtras provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = JarvisTypography,
            shapes = JarvisShapes,
            content = content
        )
    }
}
