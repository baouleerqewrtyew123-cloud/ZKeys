package com.zkeys.keyboard.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zkeys.keyboard.Icons

/** Цвета панели подсказок (ARGB, как в Theme). */
data class StripColors(
    val text: Int = 0xFFEDEDED.toInt(),
    val hint: Int = 0xFF8E8E93.toInt(),
    val accent: Int = 0xFFD97757.toInt(),
    val pillBg: Int = 0x26FFFFFF,
    val pillText: Int = 0xFFEDEDED.toInt(),
    val pressed: Int = 0x33FFFFFF,
    val border: Int = 0x33FFFFFF
)

/**
 * Состояние Compose-панели подсказок.
 *
 * center — самый вероятный кандидат (в центре, автозамена по пробелу),
 * left/right — альтернативы по бокам.
 */
data class SuggestionStripState(
    val left: String? = null,
    val center: String? = null,
    val right: String? = null,
    val typedFirst: Boolean = false,
    val fixLabel: String? = null,
    val busy: Boolean = false,
    val colors: StripColors = StripColors(),
    val fontSizeSp: Float = 16f,
    val barHeightDp: Float = 38f
)

/**
 * Верхняя панель подсказок на Jetpack Compose.
 *
 * Слева — меню и ИИ, в центре — три кандидата (центральный выделен),
 * справа — пилюля «Исправить» и эмодзи. Иконки рисуются тем же кодом,
 * что и в Canvas-клавиатуре (Icons.draw), через nativeCanvas.
 */
@Composable
fun SuggestionStrip(
    state: SuggestionStripState,
    onSuggestion: (String) -> Unit,
    onMenu: () -> Unit,
    onAi: () -> Unit,
    onFix: () -> Unit,
    onEmoji: () -> Unit,
    modifier: Modifier = Modifier
) {
    val h = (state.barHeightDp * 1.1f).dp
    val iconSize = (state.barHeightDp * 0.86f).dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(h)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StripIcon("grid", Color(state.colors.hint), iconSize, onMenu)
        StripIcon(
            "sparkle",
            Color(if (state.busy) state.colors.accent else state.colors.hint),
            iconSize,
            onAi
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SuggestionSlot(state.left, state, false, onSuggestion, Modifier.weight(1f))
            SuggestionSlot(state.center, state, true, onSuggestion, Modifier.weight(1f))
            SuggestionSlot(state.right, state, false, onSuggestion, Modifier.weight(1f))
        }

        if (state.fixLabel != null) {
            FixPill(state, onFix, iconSize)
        }
        StripIcon("emoji", Color(state.colors.hint), iconSize, onEmoji)
    }
}

@Composable
private fun RowScope.SuggestionSlot(
    text: String?,
    state: SuggestionStripState,
    center: Boolean,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(enabled = text != null) {
                if (text != null) onSuggestion(text)
            },
        contentAlignment = Alignment.Center
    ) {
        if (text != null) {
            val bg = if (center && !state.typedFirst) Color(state.colors.pressed) else Color.Transparent
            BasicText(
                text = text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    color = if (center) Color(state.colors.text) else Color(state.colors.hint),
                    fontSize = state.fontSizeSp.sp,
                    fontWeight = if (center) FontWeight.SemiBold else FontWeight.Normal
                ),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .then(
                        if (bg != Color.Transparent) {
                            Modifier.background(bg, RoundedCornerShape(50))
                        } else {
                            Modifier
                        }
                    )
            )
        }
    }
}

@Composable
private fun FixPill(state: SuggestionStripState, onFix: () -> Unit, iconSize: Dp) {
    val label = if (state.busy) "…" else state.fixLabel ?: return
    Row(
        modifier = Modifier
            .height((state.barHeightDp * 0.72f).dp)
            .background(Color(state.colors.pillBg), RoundedCornerShape(50))
            .clickable { onFix() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StripIcon("sparkle", Color(state.colors.accent), iconSize * 0.55f, onFix)
        BasicText(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                color = if (state.busy) Color(state.colors.accent) else Color(state.colors.pillText),
                fontSize = (state.fontSizeSp * 0.82f).sp
            ),
            modifier = Modifier.padding(start = 2.dp)
        )
    }
}

@Composable
private fun StripIcon(name: String, color: Color, size: Dp, onClick: () -> Unit) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Box(
        modifier = Modifier
            .size(size)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val s = this.size.minDimension
            drawIntoCanvas { canvas ->
                paint.color = color.toArgb()
                Icons.draw(
                    canvas.nativeCanvas,
                    name,
                    w / 2f,
                    h / 2f,
                    s * 0.46f,
                    paint,
                    name == "sparkle"
                )
            }
        }
    }
}
