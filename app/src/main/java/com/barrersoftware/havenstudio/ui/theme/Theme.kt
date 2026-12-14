package com.barrersoftware.havenstudio.ui.theme

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val HavenBg = Color(0xFF07070D)
val HavenSurface = Color(0xFF11111C)
val HavenSurfaceElevated = Color(0xFF1A1A2B)
val HavenBorder = Color(0xFF282842)
val HavenViolet = Color(0xFF8B5CF6)
val HavenVioletBright = Color(0xFFA78BFA)
val HavenCyan = Color(0xFF06B6D4)
val HavenCyanBright = Color(0xFF67E8F9)
val HavenGreen = Color(0xFF10B981)
val HavenAmber = Color(0xFFF59E0B)
val HavenEmber = Color(0xFFFF6A2B)
val HavenRed = Color(0xFFEF4444)
val HavenTextPrimary = Color(0xFFF1F5F9)
val HavenTextMuted = Color(0xFF94A3B8)

private val HavenDarkColorScheme = darkColorScheme(
    primary = HavenVioletBright,
    onPrimary = Color(0xFF0B061A),
    primaryContainer = Color(0xFF2E1E59),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = HavenCyanBright,
    onSecondary = Color(0xFF031A21),
    secondaryContainer = Color(0xFF0E3A4A),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = HavenEmber,
    background = HavenBg,
    onBackground = HavenTextPrimary,
    surface = HavenSurface,
    onSurface = HavenTextPrimary,
    surfaceVariant = HavenSurfaceElevated,
    onSurfaceVariant = HavenTextMuted,
    outline = HavenBorder,
    error = HavenRed,
    onError = Color.White
)

@Composable
fun HavenStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HavenDarkColorScheme,
        content = content
    )
}

@Composable
fun StatusDot(online: Boolean, sizeDp: Int = 8) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (online) HavenGreen else HavenRed)
    )
}

@Composable
fun BadgePill(
    text: String,
    accent: Color = HavenVioletBright,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun Base64BitmapImage(
    base64: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit
) {
    val bitmap = remember(base64) {
        runCatching {
            val clean = base64.substringAfter("base64,", base64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(
            modifier = modifier.background(HavenSurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Text("Unable to decode image", color = HavenTextMuted, fontSize = 12.sp)
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}

fun formatEta(seconds: Double): String {
    if (seconds <= 0.0 || seconds.isNaN() || seconds.isInfinite()) return "—"
    val total = seconds.toInt()
    val m = total / 60
    val s = total % 60
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}

@Composable
fun CategoryBadge(category: String) {
    val (label, color) = when (category.uppercase()) {
        "CORE_IDENTITY" -> "CORE IDENTITY" to HavenVioletBright
        "EPISODIC" -> "EPISODIC" to HavenCyanBright
        "SEMANTIC" -> "SEMANTIC" to HavenGreen
        "EMOTIONAL" -> "EMOTIONAL" to HavenAmber
        else -> category.uppercase() to HavenTextMuted
    }
    BadgePill(text = label, accent = color)
}
