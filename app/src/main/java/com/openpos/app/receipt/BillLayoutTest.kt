package com.openpos.app.receipt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillLayoutTest {

    @Test
    fun collapse_closesDeadBandAndPullsLowerBlocksUp() {
        val header = BillElement(id = "h", type = ElementType.TEXT, x = 8f, y = 8f, width = 368f, height = 30f)
        val optionalCustomer = BillElement(id = "c", type = ElementType.DYNAMIC_FIELD, x = 8f, y = 42f, width = 368f, height = 24f)
        val table = BillElement(id = "t", type = ElementType.ITEMS_TABLE, x = 8f, y = 70f, width = 368f, height = 100f)

        val collapsed = BillLayout.collapse(listOf(header, optionalCustomer, table), removed = setOf("c"))

        assertEquals(2, collapsed.size)
        val placedHeader = collapsed.first { it.id == "h" }
        val placedTable = collapsed.first { it.id == "t" }
        assertEquals(8f, placedHeader.y, 0.01f)
        assertEquals(42f, placedTable.y, 0.01f)
    }

    @Test
    fun flow_expandsItemsTableAndShiftsFooterDownPreservingGap() {
        val table = BillElement(id = "t", type = ElementType.ITEMS_TABLE, x = 8f, y = 50f, width = 368f, height = 100f)
        val total = BillElement(id = "tot", type = ElementType.DYNAMIC_FIELD, x = 8f, y = 160f, width = 368f, height = 32f)

        val flowed = BillLayout.flow(listOf(table, total)) { el ->
            if (el.id == "t") 240f else el.height
        }

        val placedTable = flowed.first { it.id == "t" }
        val placedTotal = flowed.first { it.id == "tot" }
        assertEquals(240f, placedTable.height, 0.01f)
        assertEquals(300f, placedTotal.y, 0.01f)
    }

    @Test
    fun insert_placesBlockAfterTargetAndPushesLowerElements() {
        val top = BillElement(id = "top", type = ElementType.TEXT, x = 8f, y = 10f, width = 368f, height = 20f)
        val bottom = BillElement(id = "bot", type = ElementType.TEXT, x = 8f, y = 34f, width = 368f, height = 20f)
        val inserted = BillElement(id = "mid", type = ElementType.QR_CODE, x = 132f, y = 0f, width = 120f, height = 120f)

        val result = BillLayout.insert(listOf(top, bottom), inserted, after = top)

        val placedMid = result.first { it.id == "mid" }
        val placedBot = result.first { it.id == "bot" }
        assertEquals(34f, placedMid.y, 0.01f)
        assertEquals(158f, placedBot.y, 0.01f)
    }

    @Test
    fun resizedTo_scalesBetween58mmAnd80mmWithinBounds() {
        val template58 = ReceiptTemplate(
            paperWidthMm = 58,
            elements = listOf(
                BillElement(id = "b1", type = ElementType.TEXT, x = 8f, y = 8f, width = 368f, height = 28f)
            )
        )

        val template80 = template58.resizedTo(80)
        val scaledBlock = template80.elements.first()

        assertEquals(80, template80.paperWidthMm)
        assertTrue(scaledBlock.x >= 0f)
        assertTrue(scaledBlock.x + scaledBlock.width <= template80.widthDp + 0.5f)
    }
}
