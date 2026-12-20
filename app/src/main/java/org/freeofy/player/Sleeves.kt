// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeofy.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

private val palettes = listOf(
    0xff1449e9 to 0xff85d9ff, 0xff380f73 to 0xffed91df,
    0xffa72133 to 0xffffc467, 0xff091640 to 0xff348dff,
    0xff69215c to 0xffff7f88, 0xff2d19a6 to 0xff97b7ff,
    0xff883000 to 0xffffca6c, 0xff171350 to 0xffde5257
)

// Locally drawn sleeves keep tracks with no embedded artwork distinguishable offline.
@Composable fun Sleeve(seed: Int, modifier: Modifier) {
    Canvas(modifier.clipToBounds()) {
        val (low, high) = palettes[seed.mod(palettes.size)]
        val dark = Color(low)
        val light = Color(high)
        val u = size.minDimension / 100f
        val ink = Color(0xff0b1022)
        drawRect(Brush.linearGradient(listOf(dark, light)))
        when (seed.mod(4)) {
            0 -> {
                val vinyl = Offset(57*u, 48*u)
                drawCircle(ink, 43*u, vinyl)
                for (i in 16..42 step 2) drawCircle(light.copy(.23f), i*u, vinyl, style = Stroke(.35f*u))
                for (angle in listOf(30f, 210f)) drawArc(Color.White.copy(.1f), angle, 36f, true,
                    vinyl - Offset(43*u,43*u), Size(86*u,86*u))
                drawCircle(dark, 15*u, vinyl)
                drawCircle(light, 12*u, vinyl, style = Stroke(1*u))
                drawCircle(Color.White, 2*u, vinyl)
                rotate(-15f) { drawRect(Brush.verticalGradient(listOf(light,dark)),Offset(-25*u,-20*u), Size(48*u,145*u)) }
            }
            1 -> {
                drawCircle(light, 26*u, Offset(62*u,39*u))
                for (i in 0..7) {
                    val y = (48+i*7)*u
                    val hill = Path().apply {
                        moveTo(0f, y)
                        cubicTo(35*u, y-39*u, 61*u, y+29*u, size.width, y-12*u)
                        lineTo(size.width,size.height); lineTo(0f,size.height); close()
                    }
                    drawPath(hill, lerp(light,ink,(i+1)/8f))
                }
            }
            2 -> rotate(32f) {
                for (i in 0..15) {
                    val x = (-20+i*9)*u
                    val y = (45+sin(i*.65f)*25)*u
                    drawRoundRect(if (i%3 == 0) dark else ink, Offset(x,y-55*u),Size(7*u,90*u), CornerRadius(4*u))
                    drawCircle(Color.White.copy(.85f), 3.5f*u, Offset(x+3.5f*u,y+40*u))
                }
            }
            else -> {
                for (i in 0..26) {
                    rotate(i * 7f) {
                        drawOval(Color.White.copy(.68f), Offset(12*u,31*u), Size(76*u,38*u), style=Stroke(.85f*u))
                    }
                }
                drawCircle(light,10*u)
            }
        }
    }
}
