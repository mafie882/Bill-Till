package com.openpos.app.ui.sales

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem
import com.openpos.app.receipt.BillData
import com.openpos.app.receipt.ReceiptRenderer
import com.openpos.app.receipt.TemplateStore

/**
 * The bill as the owner designed it (Settings → bill designer), drawn by the same renderer that
 * prints it, so the screen, the thermal printer, the PDF and the A4 print all look alike.
 */
@Composable
fun DesignedBill(
    sale: Sale,
    items: List<SaleItem>,
    duePayments: List<DuePayment>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Built on the main thread, once per bill: it reads the settings and decodes the logo.
    val bill = remember(sale, items, duePayments) {
        val renderer = ReceiptRenderer(BillData.of(context, sale, items, duePayments))
        renderer to renderer.layout(TemplateStore.load(context))
    }
    val (renderer, laid) = bill

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = 480.dp)) {
            val unit = constraints.maxWidth / laid.widthDp // pixels per template unit
            val height = with(LocalDensity.current) { (laid.canvasHeightDp * unit).toDp() }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                withTransform({ scale(unit, unit, Offset.Zero) }) {
                    drawRect(Color.White, size = Size(laid.widthDp, laid.canvasHeightDp))
                    drawIntoCanvas { canvas ->
                        renderer.drawFrame(canvas.nativeCanvas, laid)
                        laid.elements.forEach { renderer.draw(canvas.nativeCanvas, it) }
                    }
                }
            }
        }
    }
}
