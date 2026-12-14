package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.config.BrandMetadata

/**
 * Original TJ🪾VPN vector emblem: a protective shield framing a geometric tree trunk and branching
 * encrypted network nodes.
 */
@Composable
fun TjTreeLogo(
  modifier: Modifier = Modifier,
  size: Dp = 64.dp,
  primaryAccent: Color = MaterialTheme.colorScheme.primary,
  trunkColor: Color = MaterialTheme.colorScheme.onBackground,
) {
  Canvas(
    modifier =
      modifier.size(size).semantics { contentDescription = "${BrandMetadata.ASCII_NAME} tree emblem" }
  ) {
    val w = this.size.width
    val h = this.size.height
    val strokeThin = w * 0.042f
    val strokeTrunk = w * 0.055f

    // Shield outline
    val shield =
      Path().apply {
        moveTo(w * 0.50f, h * 0.08f)
        lineTo(w * 0.86f, h * 0.22f)
        lineTo(w * 0.86f, h * 0.52f)
        cubicTo(w * 0.86f, h * 0.74f, w * 0.68f, h * 0.88f, w * 0.50f, h * 0.94f)
        cubicTo(w * 0.32f, h * 0.88f, w * 0.14f, h * 0.74f, w * 0.14f, h * 0.52f)
        lineTo(w * 0.14f, h * 0.22f)
        close()
      }

    drawPath(
      path = shield,
      brush =
        Brush.verticalGradient(
          colors = listOf(primaryAccent.copy(alpha = 0.20f), primaryAccent.copy(alpha = 0.03f))
        ),
    )
    drawPath(
      path = shield,
      color = primaryAccent,
      style = Stroke(width = strokeThin, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // Tree trunk ("T" / "J" inspired spine)
    drawLine(
      color = trunkColor,
      start = Offset(w * 0.50f, h * 0.80f),
      end = Offset(w * 0.50f, h * 0.34f),
      strokeWidth = strokeTrunk,
      cap = StrokeCap.Round,
    )
    // Root anchor
    drawLine(
      color = trunkColor,
      start = Offset(w * 0.36f, h * 0.80f),
      end = Offset(w * 0.64f, h * 0.80f),
      strokeWidth = strokeThin,
      cap = StrokeCap.Round,
    )

    // Canopy branches + network nodes
    val branches =
      listOf(
        Offset(w * 0.50f, h * 0.58f) to Offset(w * 0.28f, h * 0.44f),
        Offset(w * 0.50f, h * 0.58f) to Offset(w * 0.72f, h * 0.44f),
        Offset(w * 0.50f, h * 0.44f) to Offset(w * 0.34f, h * 0.28f),
        Offset(w * 0.50f, h * 0.44f) to Offset(w * 0.66f, h * 0.28f),
      )

    branches.forEach { (start, end) ->
      drawLine(
        color = primaryAccent,
        start = start,
        end = end,
        strokeWidth = strokeThin,
        cap = StrokeCap.Round,
      )
      drawCircle(color = trunkColor, radius = w * 0.042f, center = end)
      drawCircle(color = primaryAccent, radius = w * 0.024f, center = end)
    }

    // Crown apex node
    val apex = Offset(w * 0.50f, h * 0.23f)
    drawLine(
      color = primaryAccent,
      start = Offset(w * 0.50f, h * 0.34f),
      end = apex,
      strokeWidth = strokeThin,
      cap = StrokeCap.Round,
    )
    drawCircle(color = primaryAccent, radius = w * 0.052f, center = apex)
  }
}

@Composable
fun StatusPill(
  text: String,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .clip(CircleShape)
        .background(accentColor.copy(alpha = 0.14f))
        .border(width = 1.dp, color = accentColor.copy(alpha = 0.35f), shape = CircleShape)
        .padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(accentColor))
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = accentColor,
    )
  }
}
