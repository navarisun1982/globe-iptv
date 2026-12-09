package com.globeiptv.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.globeiptv.core.model.StreamingService

/**
 * Crisp, zero-latency Canvas + typography brand marks for Popular Services cards
 * (shared across both Mobile and 4K Android TV without external network image failures).
 */
@Composable
fun StreamingServiceLogo(
    service: StreamingService,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val fgOverride = if (isSelected) Color(0xFF0A0A0F) else null
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (service) {
            StreamingService.NETFLIX -> {
                BasicText(
                    text = "NETFLIX",
                    style = TextStyle(
                        color = fgOverride ?: Color(0xFFE50914),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.6.sp,
                    ),
                )
            }

            StreamingService.DISNEY_PLUS -> {
                val blue = fgOverride ?: Color(0xFF0057E7)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(modifier = Modifier.width(68.dp).height(14.dp)) {
                        drawArc(
                            color = blue,
                            startAngle = 195f,
                            sweepAngle = 148f,
                            useCenter = false,
                            topLeft = Offset(0f, size.height * 0.2f),
                            size = Size(size.width, size.height * 1.9f),
                            style = Stroke(width = 3.2f, cap = StrokeCap.Round),
                        )
                    }
                    BasicText(
                        text = "Disney+",
                        style = TextStyle(
                            color = blue,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontStyle = FontStyle.Italic,
                        ),
                    )
                }
            }

            StreamingService.PRIME_VIDEO -> {
                val cyan = fgOverride ?: Color(0xFF00A8E1)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        text = "prime video",
                        style = TextStyle(
                            color = cyan,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.3).sp,
                        ),
                    )
                    Canvas(modifier = Modifier.width(56.dp).height(10.dp)) {
                        val path = Path().apply {
                            moveTo(4f, 2f)
                            quadraticTo(size.width * 0.5f, size.height * 1.35f, size.width - 6f, 2f)
                        }
                        drawPath(path, color = cyan, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                        // Arrow tip
                        drawLine(
                            color = cyan,
                            start = Offset(size.width - 12f, 1f),
                            end = Offset(size.width - 5f, 2f),
                            strokeWidth = 3f,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = cyan,
                            start = Offset(size.width - 8f, 8f),
                            end = Offset(size.width - 5f, 2f),
                            strokeWidth = 3f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            StreamingService.APPLE_TV -> {
                val dark = fgOverride ?: Color(0xFF111111)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        // Apple body
                        drawCircle(color = dark, radius = size.minDimension * 0.38f, center = Offset(size.width * 0.48f, size.height * 0.60f))
                        // Leaf
                        drawArc(
                            color = dark,
                            startAngle = -60f,
                            sweepAngle = 120f,
                            useCenter = true,
                            topLeft = Offset(size.width * 0.46f, 0f),
                            size = Size(size.width * 0.34f, size.height * 0.34f),
                        )
                    }
                    BasicText(
                        text = "tv+",
                        style = TextStyle(
                            color = dark,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp,
                        ),
                    )
                }
            }

            StreamingService.MAX -> {
                val blue = fgOverride ?: Color(0xFF002BE7)
                BasicText(
                    text = "max",
                    style = TextStyle(
                        color = blue,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp,
                    ),
                )
            }

            StreamingService.HULU -> {
                val green = fgOverride ?: Color(0xFF1CE783)
                BasicText(
                    text = "hulu",
                    style = TextStyle(
                        color = green,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.4.sp,
                    ),
                )
            }

            StreamingService.PARAMOUNT -> {
                val blue = fgOverride ?: Color(0xFF0064FF)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(modifier = Modifier.width(34.dp).height(14.dp)) {
                        val peak = Path().apply {
                            moveTo(4f, size.height)
                            lineTo(size.width * 0.5f, 3f)
                            lineTo(size.width - 4f, size.height)
                            close()
                        }
                        drawPath(peak, color = blue)
                    }
                    BasicText(
                        text = "Paramount+",
                        style = TextStyle(
                            color = blue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                    )
                }
            }
        }
    }
}
