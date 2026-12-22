package com.openpos.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.openpos.app.ui.receipt.BillDesignerScreen
import com.openpos.app.ui.receipt.BillDesignerViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignerReproTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shot(): Bitmap {
        compose.waitForIdle()
        return compose.runOnUiThread {
            val v = compose.activity.window.decorView
            Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        }
    }

    /** Pixels that differ inside the preview. */
    private fun changed(a: Bitmap, b: Bitmap): Int {
        val r = compose.onNodeWithTag("receipt-canvas").fetchSemanticsNode().boundsInRoot
        var n = 0
        for (y in r.top.toInt() until minOf(r.bottom.toInt(), a.height))
            for (x in r.left.toInt() until minOf(r.right.toInt(), a.width))
                if (a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    @Test fun buttonsChangeTheSelectedLine() {
        val vm = BillDesignerViewModel()
        compose.setContent { BillDesignerScreen(onBack = {}, vm = vm) }
        compose.waitForIdle()
        val template = vm.template!!
        template.elements.forEach { println("BLOCK ${it.type} y=${it.y} w=${it.width} h=${it.height} ${it.content}") }
        val target = template.elements.first { it.isText && "||" !in it.content && it.content.isNotBlank() }

        compose.onNodeWithTag("receipt-canvas").performTouchInput {
            val unit = width / (template.widthDp + 40f)
            click(Offset((target.x + target.width / 2 + 20) * unit, (target.y + target.height / 2 + 20) * unit))
        }
        compose.waitForIdle()
        println("SELECTED ${vm.selected?.content} wanted ${target.content}")

        for (label in listOf("Font:", "Align:", "Align:", "Shape:", "Inverted")) {
            val before = shot()
            val was = vm.selected
            compose.onNode(hasText(label, substring = true) and hasClickAction())
                .performScrollTo().performTouchInput { click() }
            val after = shot()
            println("BUTTON $label stateChanged=${was != vm.selected} pixelsChanged=${changed(before, after)} now=${vm.selected?.fontStyle}/${vm.selected?.textAlign}/${vm.selected?.shape}")
        }

        val before = shot()
        val was = vm.selected
        compose.onNode(hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo(was!!.fontSize, 12f..64f, 0)))
            .performTouchInput { swipeRight() }
        println("SLIDER size ${was.fontSize} -> ${vm.selected?.fontSize} pixelsChanged=${changed(before, shot())}")

        compose.onNode(hasText("Style", substring = true) and hasClickAction()).performScrollTo().performTouchInput { click() }
        compose.waitForIdle()
        for (label in listOf("Serif", "Underline")) {
            val old = vm.selected
            compose.onNode(hasText(label) and hasClickAction()).performScrollTo().performTouchInput { click() }
            compose.waitForIdle()
            println("SHEET $label stateChanged=${old != vm.selected}")
        }
    }

    @Test fun sweepEveryLine() {
        val vm = BillDesignerViewModel()
        compose.setContent { BillDesignerScreen(onBack = {}, vm = vm) }
        compose.waitForIdle()
        for (kind in com.openpos.app.receipt.DocKind.entries) {
            compose.runOnUiThread { vm.switchKind(compose.activity, kind) }
            compose.waitForIdle()
            for (id in vm.template!!.elements.map { it.id }) {
                compose.runOnUiThread { vm.selectedId = id; vm.reveal = id }
                compose.waitForIdle()
                val e = vm.selected ?: continue
                if (!e.isText && e.type != com.openpos.app.receipt.ElementType.ITEMS_TABLE) continue
                for (label in listOf("Font:", "Align:")) {
                    val before = shot()
                    compose.onNode(hasText(label, substring = true) and hasClickAction())
                        .performScrollTo().performTouchInput { click() }
                    val n = changed(before, shot())
                    if (n == 0) println("NOCHANGE $kind $label ${e.content.replace('\n', ' ')}")
                }
            }
            println("SWEPT $kind")
        }
    }
}
