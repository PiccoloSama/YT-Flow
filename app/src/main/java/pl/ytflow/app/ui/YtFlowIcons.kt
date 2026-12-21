package pl.ytflow.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun YtFlowHomeIcon(
    tint: Color = Color.White,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(w * 0.14f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.48f)
            moveTo(w * 0.24f, h * 0.44f)
            lineTo(w * 0.24f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.44f)
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowSearchIcon(
    tint: Color = Color.White,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.10f
        val radius = w * 0.27f
        val center = Offset(w * 0.44f, h * 0.44f)
        drawCircle(color = tint, radius = radius, center = center, style = Stroke(width = strokeWidth))
        drawLine(
            color = tint,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(w * 0.85f, h * 0.85f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun YtFlowLibraryIcon(
    tint: Color = Color.White,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.22f, h * 0.16f),
            size = Size(w * 0.64f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
            style = stroke
        )
        val backPath = Path().apply {
            moveTo(w * 0.14f, h * 0.34f)
            lineTo(w * 0.14f, h * 0.82f)
            lineTo(w * 0.70f, h * 0.82f)
        }
        drawPath(backPath, color = tint, style = stroke)
        val playPath = Path().apply {
            moveTo(w * 0.46f, h * 0.34f)
            lineTo(w * 0.65f, h * 0.44f)
            lineTo(w * 0.46f, h * 0.54f)
            close()
        }
        drawPath(playPath, color = tint)
    }
}

@Composable
internal fun YtFlowSettingsIcon(
    tint: Color = Color.White,
    holeColor: Color = Color(0xFF18181D),
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val radius = this.size.minDimension * 0.27f
        val spokeInner = this.size.minDimension * 0.32f
        val spokeOuter = this.size.minDimension * 0.46f
        for (index in 0 until 8) {
            val angle = index * (PI / 4.0)
            val start = Offset(
                center.x + (cos(angle) * spokeInner).toFloat(),
                center.y + (sin(angle) * spokeInner).toFloat()
            )
            val end = Offset(
                center.x + (cos(angle) * spokeOuter).toFloat(),
                center.y + (sin(angle) * spokeOuter).toFloat()
            )
            drawLine(
                color = tint,
                start = start,
                end = end,
                strokeWidth = this.size.minDimension * 0.15f,
                cap = StrokeCap.Round
            )
        }
        drawCircle(tint, radius = radius, center = center)
        drawCircle(holeColor, radius = radius * 0.48f, center = center)
    }
}

@Composable
internal fun YtFlowPlayIcon(
    tint: Color = Color.White,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.28f, h * 0.18f)
            lineTo(w * 0.84f, h * 0.50f)
            lineTo(w * 0.28f, h * 0.82f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
internal fun YtFlowPauseIcon(
    tint: Color = Color.White,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barWidth = w * 0.20f
        val corner = CornerRadius(w * 0.06f, w * 0.06f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, h * 0.20f),
            size = Size(barWidth, h * 0.60f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.56f, h * 0.20f),
            size = Size(barWidth, h * 0.60f),
            cornerRadius = corner
        )
    }
}

@Composable
internal fun YtFlowVolumeIcon(
    muted: Boolean,
    tint: Color = Color.White,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val speaker = Path().apply {
            moveTo(w * 0.14f, h * 0.38f)
            lineTo(w * 0.32f, h * 0.38f)
            lineTo(w * 0.52f, h * 0.20f)
            lineTo(w * 0.52f, h * 0.80f)
            lineTo(w * 0.32f, h * 0.62f)
            lineTo(w * 0.14f, h * 0.62f)
            close()
        }
        drawPath(speaker, color = tint)
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        if (muted) {
            drawLine(tint, Offset(w * 0.64f, h * 0.36f), Offset(w * 0.88f, h * 0.64f), w * 0.09f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.88f, h * 0.36f), Offset(w * 0.64f, h * 0.64f), w * 0.09f, StrokeCap.Round)
        } else {
            drawArc(
                color = tint, startAngle = -45f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(w * 0.44f, h * 0.32f), size = Size(w * 0.28f, h * 0.36f), style = stroke
            )
            drawArc(
                color = tint, startAngle = -48f, sweepAngle = 96f, useCenter = false,
                topLeft = Offset(w * 0.42f, h * 0.18f), size = Size(w * 0.48f, h * 0.64f), style = stroke
            )
        }
    }
}

@Composable
internal fun YtFlowFullscreenIcon(
    isFullscreen: Boolean,
    tint: Color = Color.White,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            if (!isFullscreen) {
                moveTo(w * 0.18f, h * 0.38f); lineTo(w * 0.18f, h * 0.18f); lineTo(w * 0.38f, h * 0.18f)
                moveTo(w * 0.62f, h * 0.18f); lineTo(w * 0.82f, h * 0.18f); lineTo(w * 0.82f, h * 0.38f)
                moveTo(w * 0.82f, h * 0.62f); lineTo(w * 0.82f, h * 0.82f); lineTo(w * 0.62f, h * 0.82f)
                moveTo(w * 0.38f, h * 0.82f); lineTo(w * 0.18f, h * 0.82f); lineTo(w * 0.18f, h * 0.62f)
            } else {
                moveTo(w * 0.38f, h * 0.18f); lineTo(w * 0.38f, h * 0.38f); lineTo(w * 0.18f, h * 0.38f)
                moveTo(w * 0.62f, h * 0.18f); lineTo(w * 0.62f, h * 0.38f); lineTo(w * 0.82f, h * 0.38f)
                moveTo(w * 0.82f, h * 0.62f); lineTo(w * 0.62f, h * 0.62f); lineTo(w * 0.62f, h * 0.82f)
                moveTo(w * 0.18f, h * 0.62f); lineTo(w * 0.38f, h * 0.62f); lineTo(w * 0.38f, h * 0.82f)
            }
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowSeekArrowIcon(
    isBackward: Boolean,
    tint: Color = Color.White,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawArc(
            color = tint,
            startAngle = if (isBackward) -150f else -30f,
            sweepAngle = if (isBackward) 250f else -250f,
            useCenter = false,
            topLeft = Offset(w * 0.18f, h * 0.22f),
            size = Size(w * 0.64f, h * 0.64f),
            style = stroke
        )
        val arrowHead = Path().apply {
            if (isBackward) {
                moveTo(w * 0.24f, h * 0.16f)
                lineTo(w * 0.18f, h * 0.38f)
                lineTo(w * 0.40f, h * 0.34f)
            } else {
                moveTo(w * 0.76f, h * 0.16f)
                lineTo(w * 0.82f, h * 0.38f)
                lineTo(w * 0.60f, h * 0.34f)
            }
        }
        drawPath(arrowHead, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowCloseIcon(
    tint: Color = Color.White,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.11f
        drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), strokeWidth, StrokeCap.Round)
    }
}

@Composable
internal fun YtFlowExpandIcon(
    tint: Color = Color.White,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.78f)
            lineTo(w * 0.78f, h * 0.22f)
            moveTo(w * 0.44f, h * 0.22f)
            lineTo(w * 0.78f, h * 0.22f)
            lineTo(w * 0.78f, h * 0.56f)
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowBackIcon(
    tint: Color = Color.White,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(w * 0.80f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.50f)
            moveTo(w * 0.46f, h * 0.24f)
            lineTo(w * 0.20f, h * 0.50f)
            lineTo(w * 0.46f, h * 0.76f)
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowRefreshIcon(
    tint: Color = Color.White,
    size: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawArc(
            color = tint, startAngle = -60f, sweepAngle = 290f, useCenter = false,
            topLeft = Offset(w * 0.16f, h * 0.16f), size = Size(w * 0.68f, h * 0.68f), style = stroke
        )
        val arrow = Path().apply {
            moveTo(w * 0.66f, h * 0.12f)
            lineTo(w * 0.84f, h * 0.26f)
            lineTo(w * 0.64f, h * 0.38f)
        }
        drawPath(arrow, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowCheckIcon(
    tint: Color = Color.White,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.76f)
            lineTo(w * 0.84f, h * 0.26f)
        }
        drawPath(path, color = tint, style = stroke)
    }
}

@Composable
internal fun YtFlowStarIcon(
    filled: Boolean,
    tint: Color = Color.White,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val outerR = this.size.minDimension * 0.44f
        val innerR = outerR * 0.44f
        val path = Path().apply {
            for (i in 0 until 10) {
                val angle = -PI / 2.0 + i * (PI / 5.0)
                val r = if (i % 2 == 0) outerR else innerR
                val x = cx + (cos(angle) * r).toFloat()
                val y = cy + (sin(angle) * r).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        if (filled) {
            drawPath(path, color = tint)
        } else {
            drawPath(path, color = tint, style = Stroke(width = this.size.minDimension * 0.09f, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun YtFlowShareIcon(
    tint: Color = Color.White,
    size: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.11f
        val left = Offset(w * 0.24f, h * 0.50f)
        val topRight = Offset(w * 0.74f, h * 0.22f)
        val bottomRight = Offset(w * 0.74f, h * 0.78f)
        drawLine(tint, left, topRight, strokeWidth, StrokeCap.Round)
        drawLine(tint, left, bottomRight, strokeWidth, StrokeCap.Round)
        val dotRadius = w * 0.13f
        drawCircle(tint, radius = dotRadius, center = left)
        drawCircle(tint, radius = dotRadius, center = topRight)
        drawCircle(tint, radius = dotRadius, center = bottomRight)
    }
}

@Composable
internal fun YtFlowLoopIcon(
    tint: Color = Color.White,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val topPath = Path().apply {
            moveTo(w * 0.22f, h * 0.44f)
            lineTo(w * 0.22f, h * 0.28f)
            lineTo(w * 0.78f, h * 0.28f)
            moveTo(w * 0.64f, h * 0.14f)
            lineTo(w * 0.80f, h * 0.28f)
            lineTo(w * 0.64f, h * 0.42f)
        }
        val bottomPath = Path().apply {
            moveTo(w * 0.78f, h * 0.56f)
            lineTo(w * 0.78f, h * 0.72f)
            lineTo(w * 0.22f, h * 0.72f)
            moveTo(w * 0.36f, h * 0.58f)
            lineTo(w * 0.20f, h * 0.72f)
            lineTo(w * 0.36f, h * 0.86f)
        }
        drawPath(topPath, color = tint, style = stroke)
        drawPath(bottomPath, color = tint, style = stroke)
    }
}
