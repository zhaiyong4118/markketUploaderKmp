package com.example.apkmarketuploader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
internal fun ToolIcon(kind: String) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(15.dp)) {
        val w = size.width; val h = size.height; val stroke = 1.5.dp.toPx()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(w*x1,h*y1), Offset(w*x2,h*y2),stroke)
        when (kind) {
            "import", "export" -> {
                val top = if (kind == "import") .15f else .65f
                val tip = if (kind == "import") .65f else .15f
                line(.5f,top,.5f,tip)
                val tail = if (kind == "import") tip-.2f else tip+.2f
                line(.3f,tail,.5f,tip); line(.7f,tail,.5f,tip)
                line(.15f,.65f,.15f,.88f);line(.15f,.88f,.85f,.88f);line(.85f,.88f,.85f,.65f)
            }
            "external" -> {
                line(.2f,.25f,.2f,.85f); line(.2f,.85f,.8f,.85f); line(.8f,.85f,.8f,.6f)
                line(.2f,.25f,.45f,.25f); line(.45f,.55f,.85f,.15f)
                line(.58f,.15f,.85f,.15f); line(.85f,.15f,.85f,.42f)
            }
            "settings" -> {
                drawCircle(color, radius=w*.27f, style=Stroke(stroke))
                drawCircle(color, radius=w*.08f, style=Stroke(stroke))
                line(.5f,.08f,.5f,.22f); line(.5f,.78f,.5f,.92f)
                line(.08f,.5f,.22f,.5f); line(.78f,.5f,.92f,.5f)
                line(.2f,.2f,.3f,.3f); line(.7f,.7f,.8f,.8f)
                line(.2f,.8f,.3f,.7f); line(.7f,.3f,.8f,.2f)
            }
            "logs" -> {
                drawRect(color, Offset(w*.15f,h*.1f), Size(w*.7f,h*.8f), style=Stroke(stroke))
                line(.3f,.35f,.7f,.35f);line(.3f,.55f,.7f,.55f);line(.3f,.75f,.6f,.75f)
            }
            else -> {
                drawArc(color, 35f, 285f, false, Offset(w*.15f,h*.15f), Size(w*.7f,h*.7f), style=Stroke(stroke))
                line(.85f,.2f,.85f,.48f);line(.85f,.48f,.6f,.48f)
            }
        }
    }
}
