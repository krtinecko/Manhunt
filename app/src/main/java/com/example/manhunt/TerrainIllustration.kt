package com.example.manhunt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun TerrainIllustration(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 8.dp, bottomEnd = 32.dp, bottomStart = 8.dp)
    Canvas(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF263B2C), Color(0xFF182A22))))
            .border(1.dp, Color(0xFF4A6252), shape)
    ) {
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)

        val step = 24.dp.toPx()
        val grid = Color(0xFF789181).copy(alpha = 0.16f)
        for (x in 0..(size.width / step).toInt()) {
            drawLine(grid, Offset(x * step, 0f), Offset(x * step, size.height), 1.dp.toPx())
        }
        for (y in 0..(size.height / step).toInt()) {
            drawLine(grid, Offset(0f, y * step), Offset(size.width, y * step), 1.dp.toPx())
        }

        for (ring in 1..13) {
            val contour = Path()
            val radius = 0.050f * ring
            for (index in 0 until 96) {
                val angle = index * 2 * PI / 96
                val irregularity = 1 + 0.15 * sin(3 * angle + ring * 0.09) + 0.11 * cos(5 * angle)
                val x = 0.62f + (radius * irregularity * cos(angle)).toFloat()
                val y = 0.46f + (radius * 1.18 * irregularity * sin(angle)).toFloat()
                val coordinate = point(x, y)
                if (index == 0) contour.moveTo(coordinate.x, coordinate.y)
                else contour.lineTo(coordinate.x, coordinate.y)
            }
            contour.close()
            drawPath(contour, Color(0xFF789C80).copy(alpha = if (ring % 4 == 0) 0.69f else 0.38f), style = Stroke(1.dp.toPx()))
        }

        val trail = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.75f)
            cubicTo(size.width * 0.36f, size.height * 0.77f, size.width * 0.26f, size.height * 0.45f,
                size.width * 0.51f, size.height * 0.53f)
            cubicTo(size.width * 0.75f, size.height * 0.61f, size.width * 0.69f, size.height * 0.28f,
                size.width * 0.83f, size.height * 0.24f)
        }
        val amber = Color(0xFFF4C96B)
        drawPath(trail, amber, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))))
        drawCircle(Color(0xFF1A2A22), 6.dp.toPx(), point(0.16f, 0.75f))
        drawCircle(amber, 6.dp.toPx(), point(0.16f, 0.75f), style = Stroke(2.dp.toPx()))
        drawCircle(amber.copy(alpha = 0.17f), 13.dp.toPx(), point(0.83f, 0.24f))
        drawCircle(amber, 5.dp.toPx(), point(0.83f, 0.24f))
    }
}
