package com.billtill.app

import com.billtill.app.data.LabelCode
import com.billtill.app.data.RefundType
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.ReturnedLine
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.i18n.BillLanguage
import com.billtill.app.i18n.Lang
import com.billtill.app.i18n.docStr
import com.billtill.app.receipt.BillData
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.ReceiptPreset
import com.billtill.app.receipt.ReceiptPresets
import com.billtill.app.receipt.ReceiptRenderer
import com.billtill.app.receipt.ReceiptTemplate
import com.billtill.app.receipt.TemplateStore
import com.billtill.app.util.LabelPrint
import com.billtill.app.util.Money
import com.billtill.app.util.MoneyReceiptRender
import com.billtill.app.util.MoneyReceipts
import com.billtill.app.util.NumberToWords
import com.billtill.app.util.ProductLabel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import kotlin.math.min

/** What bills, receipts and labels say, not only that they draw. */
class ReceiptContentTest {
    private val context get() = TestShop.context
    private val repository get() = TestShop.repository

    private fun settingsBack() {
        SettingsPrefs.setBillFontSize(context, "MEDIUM")
        SettingsPrefs.setBillLanguage(context, BillLanguage.SAME_AS_APP)
        SettingsPrefs.setReceiptTemplate(context, null)
        SettingsPrefs.setPaperWidthMm(context, 58)
        Lang.refresh()
    }

    @Before fun clean() {
        TestShop.wipe()
        settingsBack()
    }

    @After fun cleanAfter() {
        TestShop.wipe()
        settingsBack()
    }

    private fun sell(quantity: Double, price: Double, paid: Double): Long = runBlocking {
        val product = TestShop.product("Item", price, 1000.0)
        repository.completeSale(
            listOf(PosRepository.CartLine(product, product.name, quantity, price, 0.0, 0.0, 0.0)),
            0.0, paid, "Cash", "Karim", null
        )
    }

    private fun billText(sale: Sale, items: List<SaleItem>, template: ReceiptTemplate = TemplateStore.load(context)): String = runBlocking {
        ReceiptRenderer(BillData.of(context, sale, items, repository.duePaymentsForSale(sale.id))).plainText(template)
    }

    private fun sale(total: Double, paid: Double = total, change: Double = 0.0, refunded: Double = 0.0, voided: Boolean = false) = Sale(
        invoiceNo = "INV-1", createdAt = 0L, subTotal = total, total = total, amountPaid = paid,
        changeDue = change, refundedAmount = refunded, isVoided = voided,
        dueAmount = (total - paid).coerceAtLeast(0.0), isPaid = paid >= total
    )

    private val oneItem = listOf(SaleItem(saleId = 0, productId = null, productName = "Rice", quantity = 1.0, unitPrice = 100.0))

    @Test fun aReturnThatOnlyReducesTheDueDoesNotSayMoneyWasRefunded() = runBlocking {
        val id = sell(quantity = 2.0, price = 500.0, paid = 400.0) // 600 due
        val line = repository.getSaleItems(id).single()
        assertTrue(repository.processReturn(ReturnRequest(id, listOf(ReturnedLine(line.id, 1.0)), RefundType.FULL), "Cash", null, null))
        val after = repository.getSale(id)!!
        assertEquals(100.0, after.dueAmount, 0.001)
        assertEquals("no money was handed back", 0.0, repository.refundsForSale(id).single().cashBack!!, 0.001)
        val text = billText(after, repository.getSaleItems(id))
        assertFalse("bill says money was refunded:\n$text", text.contains(docStr(R.string.refunded)))
    }

    @Test fun aDuePaymentReceiptForAVoidedBillIsMarkedVoid() = runBlocking {
        val id = sell(quantity = 1.0, price = 500.0, paid = 100.0)
        val payment = repository.receiveDuePayment(id, 400.0, "Cash", null, null, null, null)!!
        assertEquals(PosRepository.VoidResult.VOIDED, repository.voidSale(id, "test", null))
        val receipt = MoneyReceipts.duePayment(repository.getSale(id)!!, payment)
        val text = MoneyReceiptRender.text(context, receipt)
        assertTrue("reprint of a voided bill's receipt:\n$text", text.contains(docStr(R.string.doc_void), ignoreCase = true))
    }

    private fun advanceText(status: String): String {
        val order = AdvanceOrder(
            orderNo = "ADV-000001", customerName = "Karim", itemsDescription = "Door",
            totalEstimate = 3000.0, advanceAmount = 1000.0, status = status
        )
        return MoneyReceiptRender.text(context, MoneyReceipts.advanceOrder(order))
    }

    @Test fun aCancelledAdvanceReceiptAsksForNoBalance() {
        val text = advanceText("CANCELLED")
        assertFalse("cancelled order still asks for money:\n$text", text.contains(docStr(R.string.doc_balance_to_pay)))
    }

    @Test fun aFulfilledAdvanceReceiptAsksForNoBalance() {
        val text = advanceText("FULFILLED")
        assertFalse("fulfilled order still asks for money:\n$text", text.contains(docStr(R.string.doc_balance_to_pay)))
    }

    @Test fun aVoidedBillWhoseDesignHasNoItemsTableIsStillMarkedVoid() {
        val renderer = ReceiptRenderer(BillData.of(context, sale(100.0, voided = true), oneItem, emptyList()))
        val compact = ReceiptPresets.build(context, ReceiptPreset.COMPACT, 58)
        val design = compact.copy(elements = compact.elements.filter { it.type != ElementType.ITEMS_TABLE })
        val text = renderer.plainText(renderer.normalize(design))
        assertTrue("voided bill prints as a good one:\n$text", text.contains(docStr(R.string.doc_void), ignoreCase = true))
    }

    /** Height of the block holding [field] on a bill of [amount], default design, 58 mm, large text. */
    private fun lineHeight(field: String, amount: Double): Float {
        val renderer = ReceiptRenderer(BillData.of(context, sale(amount, paid = 0.0), oneItem, emptyList()))
        return renderer.layout(TemplateStore.load(context)).elements.first { field in it.content }.height
    }

    @Test fun aLargeTotalStaysOnOneLineOn58mmWithLargeText() {
        SettingsPrefs.setBillFontSize(context, "LARGE")
        assertEquals("TOTAL wraps", lineHeight("{{grand_total}}", 100.0), lineHeight("{{grand_total}}", 1_234_567.0), 0.5f)
    }

    @Test fun aLargeDueStaysOnOneLineOn58mmWithLargeText() {
        SettingsPrefs.setBillFontSize(context, "LARGE")
        assertEquals("DUE wraps", lineHeight("{{due_amount}}", 100.0), lineHeight("{{due_amount}}", 1_234_567.0), 0.5f)
    }

    /** The same sum as BillOutput's print adapter (private), for the most generous A4 page. */
    @Ignore("Owner to decide whether long bills get more A4 pages")
    @Test fun aSixtyLineBillIsStillReadableOnAFullPage() {
        val items = (1..60).map { SaleItem(saleId = 0, productId = null, productName = "Item $it", quantity = 1.0, unitPrice = 10.0) }
        val renderer = ReceiptRenderer(BillData.of(context, sale(600.0), items, emptyList()))
        val laid = renderer.layout(TemplateStore.load(context))
        val scale = min(100f * 72f / 25.4f / laid.widthDp, 842f / laid.canvasHeightDp)
        val size = laid.elements.first { it.type == ElementType.ITEMS_TABLE }.fontSize * scale
        assertTrue("item text prints at $size pt on a page ${laid.canvasHeightDp} dots tall", size >= 6f)
    }

    /** The first picture in an ESC/POS label stream, one Boolean per dot, row by row. */
    private fun dots(bytes: ByteArray, rows: IntRange): BooleanArray {
        val all = mutableListOf<Boolean>()
        var at = 2 // ESC @
        var width = 0
        while (at + 8 < bytes.size && bytes[at] == 0x1D.toByte() && bytes[at + 1] == 'v'.code.toByte()) {
            val rowBytes = (bytes[at + 4].toInt() and 255) + 256 * (bytes[at + 5].toInt() and 255)
            val height = (bytes[at + 6].toInt() and 255) + 256 * (bytes[at + 7].toInt() and 255)
            width = rowBytes * 8
            at += 8
            for (i in 0 until rowBytes * height) for (bit in 0 until 8) all += bytes[at + i].toInt() and (0x80 shr bit) != 0
            at += rowBytes * height
        }
        return all.subList(rows.first * width, (rows.last + 1) * width).toBooleanArray()
    }

    @Test fun aLongBanglaProductNameStaysOutOfTheBarcode() {
        fun bars(name: String) = dots(
            LabelPrint.thermalBytes(listOf(ProductLabel("P00000001", name, "৳ 100", 1)), LabelCode.BARCODE, 58),
            72..153 // below the 8-dot margin and the 64 dots kept for the name
        )
        val long = "সুগন্ধি চিনিগুঁড়া চাল ক্রিস্টাল প্রিমিয়াম ব্র্যান্ডের নিরানব্বই ".repeat(3)
        assertArrayEquals("the name is drawn over the bars", bars("Rice"), bars(long))
    }

    // ---- Checks expected to pass ----

    @Test fun everyLayoutOnBothPapersPrintsTheMoneyLines() {
        val paid = sale(1000.0, paid = 1200.0, change = 200.0, refunded = 150.0)
        val due = sale(1000.0, paid = 250.0)
        for (mm in listOf(58, 80)) for (preset in ReceiptPreset.entries) {
            val design = ReceiptPresets.build(context, preset, mm)
            val paidText = billText(paid, oneItem, design)
            for (amount in listOf(1000.0, 1200.0, 200.0, 150.0)) {
                assertTrue("$preset $mm lacks $amount:\n$paidText", paidText.contains(Money.format(amount)))
            }
            val dueText = billText(due, oneItem, design)
            assertTrue("$preset $mm due:\n$dueText", dueText.contains(Money.format(750.0)))
            val renderer = ReceiptRenderer(BillData.of(context, due, oneItem, emptyList()))
            assertEquals(if (mm == 58) 384 else 576, renderer.bitmap(renderer.normalize(design)).width)
        }
    }

    @Test fun aDesignSavedByTheFirstDesignerVersionStillPrintsEverything() {
        fun block(type: String, content: String, y: Int, height: Int = 30) =
            """{"id":"b$y","type":"$type","content":"$content","x":8,"y":$y,"width":368,"height":$height}"""
        val old = """{"paperWidthMm":58,"canvasHeightDp":300,"elements":[""" + listOf(
            block("ITEMS_TABLE", "", 8, 100),
            block("DYNAMIC_FIELD", "TOTAL||{{grand_total}}", 112),
            block("DYNAMIC_FIELD", "{{payments}}", 146),
            block("DYNAMIC_FIELD", "DUE||{{due_amount}}", 180),
            block("DYNAMIC_FIELD", "{{footer}}", 214)
        ).joinToString(",") + "]}"
        SettingsPrefs.setReceiptTemplate(context, old)
        val bill = sale(1000.0, paid = 250.0).copy(note = "Deliver on Friday")
        for (mm in listOf(58, 80)) {
            SettingsPrefs.setPaperWidthMm(context, mm)
            val design = TemplateStore.load(context)
            assertEquals(if (mm == 58) 384f else 576f, design.widthDp)
            val text = billText(bill, oneItem, design)
            for (part in listOf(Money.format(1000.0), Money.format(250.0), Money.format(750.0), "Deliver on Friday", "Rice")) {
                assertTrue("$mm lacks $part:\n$text", text.contains(part))
            }
        }
    }

    @Test fun amountsInWordsAndABanglaBill() {
        assertEquals("Zero Taka Only", NumberToWords.amountInWords(0.0))
        assertEquals("One Lakh Taka Only", NumberToWords.amountInWords(100000.0))
        assertEquals(
            "One Crore Twenty Three Lakh Forty Five Thousand Six Hundred Seventy Eight Taka and Fifty Paisa Only",
            NumberToWords.amountInWords(12345678.5)
        )
        SettingsPrefs.setBillLanguage(context, BillLanguage.BANGLA)
        Lang.refresh()
        assertEquals("এক হাজার দুইশত পঞ্চাশ টাকা পাঁচ পয়সা মাত্র", NumberToWords.amountInWords(1250.05, onBill = true))
        val text = billText(sale(1000.0, paid = 250.0), oneItem)
        for (part in listOf("সর্বমোট", "বাকি", "টাকা")) assertTrue("lacks $part:\n$text", text.contains(part))
    }
}
