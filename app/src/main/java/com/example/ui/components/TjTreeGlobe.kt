package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Original TJ tree-inspired globe visualization rendered via Compose Canvas.
 * Lightweight animation (single float phase) suitable for low-end Android devices.
 */
@Composable
fun TjTreeGlobe(
  modifier: Modifier = Modifier,
  size: Dp = 208.dp,
  primaryColor: Color = MaterialTheme.colorScheme.primary,
  outlineColor: Color = MaterialTheme.colorScheme.outline,
  nodeColor: Color = MaterialTheme.colorScheme.onBackground,
) {
  val transition = rememberInfiniteTransition(label = "globe_orbit")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 6.283185f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 12000, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "phase",
    )

  Canvas(
    modifier =
      modifier.size(size).semantics {
        contentDescription = "TJ VPN encrypted global tree network visualization"
      }
  ) {
    val cx = this.size.width / 2f
    val cy = this.size.height / 2f
    val radius = this.size.minDimension * 0.43f

    // Subtle radial backdrop (restrained, no harsh glow)
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(primaryColor.copy(alpha = 0.14f), Color.Transparent),
          center = Offset(cx, cy),
          radius = radius * 1.15f,
        ),
      radius = radius * 1.15f,
      center = Offset(cx, cy),
    )

    // Outer globe sphere & latitude/longitude arcs
    drawCircle(
      color = outlineColor,
      radius = radius,
      center = Offset(cx, cy),
      style = Stroke(width = 2.dp.toPx()),
    )
    drawCircle(
      color = primaryColor.copy(alpha = 0.25f),
      radius = radius * 0.72f,
      center = Offset(cx, cy),
      style = Stroke(width = 1.dp.toPx()),
    )

    // Equator and latitude arcs
    drawLine(
      color = outlineColor.copy(alpha = 0.8f),
      start = Offset(cx - radius, cy),
      end = Offset(cx + radius, cy),
      strokeWidth = 1.dp.toPx(),
    )
    drawLine(
      color = outlineColor.copy(alpha = 0.5f),
      start = Offset(cx - radius * 0.86f, cy - radius * 0.45f),
      end = Offset(cx + radius * 0.86f, cy - radius * 0.45f),
      strokeWidth = 1.dp.toPx(),
    )
    drawLine(
      color = outlineColor.copy(alpha = 0.5f),
      start = Offset(cx - radius * 0.86f, cy + radius * 0.45f),
      end = Offset(cx + radius * 0.86f, cy + radius * 0.45f),
      strokeWidth = 1.dp.toPx(),
    )

    // Central TJ tree spine inside globe
    val trunkBottom = Offset(cx, cy + radius * 0.52f)
    val trunkTop = Offset(cx, cy - radius * 0.15f)
    drawLine(
      color = nodeColor,
      start = trunkBottom,
      end = trunkTop,
      strokeWidth = 3.dp.toPx(),
    )
    drawLine(
      color = nodeColor,
      start = Offset(cx - radius * 0.18f, cy + radius * 0.52f),
      end = Offset(cx + radius * 0.18f, cy + radius * 0.52f),
      strokeWidth = 2.dp.toPx(),
    )

    // Tree canopy branches extending across globe latitudes
    val canopyNodes =
      listOf(
        Offset(cx - radius * 0.42f, cy - radius * 0.08f),
        Offset(cx + radius * 0.42f, cy - radius * 0.08f),
        Offset(cx - radius * 0.28f, cy - radius * 0.36f),
        Offset(cx + radius * 0.28f, cy - radius * 0.36f),
        Offset(cx, cy - radius * 0.52f),
      )

    canopyNodes.forEachIndexed { idx, node ->
      val anchor =
        if (idx < 2) Offset(cx, cy + radius * 0.12f)
        else trunkTop
      drawLine(
        color = primaryColor,
        start = anchor,
        end = node,
        strokeWidth = 2.dp.toPx(),
      )
      drawCircle(color = nodeColor, radius = 4.5.dp.toPx(), center = node)
      drawCircle(color = primaryColor, radius = 2.5.dp.toPx(), center = node)
    }

    // Orbiting telemetry node on outer perimeter
    val orbitX = cx + cos(phase) * radius
    val orbitY = cy + sin(phase) * radius
    drawCircle(color = primaryColor, radius = 4.dp.toPx(), center = Offset(orbitX, orbitY))
  }
}
