package com.billtill.app.receipt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks the saved bill design: that a design saved before the newer features
 * still loads as it was, that the new settings survive saving, and that a
 * design file from somewhere else is made safe before it is printed. Plain JVM
 * tests: no Android.
 */
class ReceiptTemplateTest {

    private fun block(
        type: ElementType = ElementType.TEXT,
        id: String = "b",
        x: Float = 8f,
        y: Float = 8f,
        width: Float = 200f,
        height: Float = 30f
    ) = BillElement(id = id, type = type, x = x, y = y, width = width, height = height)

    // ------------------------------------------------- designs saved by older versions

    /** A design exactly as the first version of the designer saved it: none of the newer fields. */
    private val oldDesign = """
        {"paperWidthMm":58,"canvasHeightDp":100.0,"elements":[
          {"id":"a","type":"TEXT","content":"Hello","x":8.0,"y":8.0,"width":368.0,"height":30.0,
           "fontSize":22.0,"fontStyle":"BOLD","textAlign":"CENTER","shape":"NONE","borderWidth":2.0,"invertedColors":false},
          {"id":"d","type":"DIVIDER","x":8.0,"y":40.0,"width":368.0,"height":10.0,"shape":"DASHED_BOX"},
          {"id":"t","type":"ITEMS_TABLE","x":8.0,"y":60.0,"width":368.0,"height":100.0}
        ]}
    """.trimIndent()

    @Test fun anOldDesignLoadsWithEveryNewSettingOff() {
        val template = ReceiptTemplate.fromJson(oldDesign)
        assertNotNull(template)
        template!!
        assertEquals(3, template.elements.size)
        assertFalse(template.pageFrame)
        assertEquals(0, template.feedMm)

        val text = template.elements[0]
        assertEquals("Hello", text.content)
        assertEquals(BillFontStyle.BOLD, text.fontStyle)
        assertEquals(BillFontFamily.DEFAULT, text.fontFamily)
        assertEquals(TextCase.AS_TYPED, text.textCase)
        assertEquals(BillVAlign.MIDDLE, text.verticalAlign)
        assertEquals(ShowWhen.ALWAYS, text.showWhen)
        assertFalse(text.underline)
        assertFalse(text.strikethrough)
        assertFalse(text.locked)
        assertEquals(0f, text.letterSpacing, 0f)
        assertEquals(1f, text.lineSpacing, 0f)

        val table = template.elements[2]
        assertEquals(TableLayout.LIST, table.tableLayout)
        assertFalse(table.serialNumbers)
        assertTrue(table.tableHeader)
    }

    @Test fun aDividerSavedAsADashedBoxStillPrintsDashed() {
        val divider = ReceiptTemplate.fromJson(oldDesign)!!.elements[1]
        assertEquals(LineStyle.DASHED, divider.lineKind)
    }

    @Test fun aNewLineStyleCountsWhenTheShapeIsNotDashed() {
        assertEquals(LineStyle.DOUBLE, block(ElementType.DIVIDER).copy(lineStyle = LineStyle.DOUBLE).lineKind)
        assertEquals(LineStyle.SOLID, block(ElementType.DIVIDER).lineKind)
    }

    // ------------------------------------------------- saving and loading

    @Test fun newSettingsSurviveSavingAndLoading() {
        val original = ReceiptTemplate(
            paperWidthMm = 80,
            elements = listOf(
                block().copy(
                    fontFamily = BillFontFamily.SERIF, underline = true, strikethrough = true,
                    letterSpacing = 0.1f, lineSpacing = 1.5f, textCase = TextCase.TITLE,
                    verticalAlign = BillVAlign.BOTTOM, showWhen = ShowWhen.HAS_REFUND, locked = true
                ),
                block(ElementType.ITEMS_TABLE, id = "t").copy(
                    tableLayout = TableLayout.COLUMNS, serialNumbers = true, tableHeader = false
                ),
                block(ElementType.BARCODE, id = "c").copy(content = "{{invoice_no}}", caption = false)
            ),
            pageFrame = true,
            feedMm = 12
        )
        assertEquals(original, ReceiptTemplate.fromJson(original.toJson()))
    }

    @Test fun anUnknownChoiceFromANewerVersionFallsBackToTheDefault() {
        val text = """{"elements":[{"id":"a","type":"TEXT","x":1,"y":1,"width":50,"height":20,"showWhen":"SOMETHING_NEW"}]}"""
        assertEquals(ShowWhen.ALWAYS, ReceiptTemplate.fromJson(text)!!.elements.single().showWhen)
    }

    @Test fun textThatIsNotADesignIsNotLoaded() {
        assertNull(ReceiptTemplate.fromJson("not json at all"))
        assertNull(ReceiptTemplate.fromJson("[1, 2, 3]"))
    }

    // ------------------------------------------------- paper size and height

    @Test fun anotherPaperWidthKeepsTheNewSettings() {
        val wide = ReceiptTemplate(paperWidthMm = 58, pageFrame = true, feedMm = 10, elements = listOf(block()))
            .resizedTo(80)
        assertEquals(80, wide.paperWidthMm)
        assertTrue(wide.pageFrame)
        assertEquals(10, wide.feedMm)
    }

    @Test fun aBarcodeKeepsItsSizeOnAnotherPaperLikeAQrCode() {
        val template = ReceiptTemplate(
            paperWidthMm = 58,
            elements = listOf(block(ElementType.BARCODE).copy(x = 100f, width = 184f))
        ).resizedTo(80)
        assertEquals(184f, template.elements.single().width, 0f)
    }

    @Test fun aFullWidthBarcodeIsBroughtInWhenTheDesignMovesToNarrowerPaper() {
        // 80 mm paper is 576 wide: a barcode across it would run off a 384-wide 58 mm roll.
        val template = ReceiptTemplate(
            paperWidthMm = 80,
            elements = listOf(block(ElementType.BARCODE).copy(x = 8f, width = 560f))
        ).resizedTo(58)
        val barcode = template.elements.single()
        assertEquals(368f, barcode.width, 0f)
        assertTrue(barcode.x >= 0f)
        assertTrue(barcode.x + barcode.width <= template.widthDp)
    }

    @Test fun aQrCodeAndALogoThatFitKeepTheirSizeOnNarrowerPaper() {
        val template = ReceiptTemplate(
            paperWidthMm = 80,
            elements = listOf(
                block(ElementType.QR_CODE, id = "q").copy(x = 208f, width = 160f, height = 160f),
                block(ElementType.LOGO, id = "l").copy(x = 224f, width = 128f, height = 96f)
            )
        ).resizedTo(58)
        assertEquals(listOf(160f, 128f), template.elements.map { it.width })
        assertTrue(template.elements.all { it.x >= 0f && it.x + it.width <= template.widthDp })
    }

    @Test fun theFeedAddsEightDotsPerMillimetreToThePrintedHeight() {
        val template = ReceiptTemplate(canvasHeightDp = 300f, feedMm = 10)
        assertEquals(380f, template.printHeightDp, 0f)
        assertEquals(300f, ReceiptTemplate(canvasHeightDp = 300f).printHeightDp, 0f)
    }

    // ------------------------------------------------- files from somewhere else

    @Test fun aDesignMadeInTheDesignerComesOutOfSanitizingUnchanged() {
        val template = ReceiptTemplate(elements = listOf(block(), block(ElementType.DIVIDER, id = "d", y = 50f, height = 10f)))
        assertEquals(template.elements, template.sanitized().elements)
    }

    @Test fun absurdSizesAreBroughtBackWithinLimits() {
        val template = ReceiptTemplate(
            paperWidthMm = 58,
            elements = listOf(
                block(y = 1e9f, width = 1e9f, height = 1e9f).copy(fontSize = 5000f, borderWidth = -4f, letterSpacing = 9f, lineSpacing = 0f),
                block(id = "n", x = Float.NaN, y = Float.NaN, width = Float.NaN, height = Float.NaN)
            ),
            feedMm = 9999
        ).sanitized()

        val big = template.elements[0]
        assertTrue(big.y <= 6000f)
        assertTrue(big.width <= template.widthDp)
        assertTrue(big.x + big.width <= template.widthDp)
        assertTrue(big.height <= 1500f)
        assertEquals(96f, big.fontSize, 0f)
        assertEquals(0f, big.borderWidth, 0f)
        assertEquals(0.5f, big.letterSpacing, 0f)
        assertEquals(0.8f, big.lineSpacing, 0f)

        val nan = template.elements[1]
        assertFalse(nan.x.isNaN() || nan.y.isNaN() || nan.width.isNaN() || nan.height.isNaN())

        assertEquals(ReceiptTemplate.MAX_FEED_MM, template.feedMm)
    }

    @Test fun aFileWithTooManyBlocksIsCut() {
        val many = (1..ReceiptTemplate.MAX_ELEMENTS + 50).map { block(id = "b$it") }
        assertEquals(ReceiptTemplate.MAX_ELEMENTS, ReceiptTemplate(elements = many).sanitized().elements.size)
    }

    @Test fun twoBlocksWithOneIdGetTheirOwn() {
        val ids = ReceiptTemplate(elements = listOf(block(id = "same"), block(id = "same"), block(id = ""))).sanitized()
            .elements.map { it.id }
        assertEquals(3, ids.toSet().size)
        assertTrue(ids.none { it.isBlank() })
    }

    @Test fun veryLongTextIsCut() {
        val template = ReceiptTemplate(elements = listOf(block().copy(content = "x".repeat(50_000)))).sanitized()
        assertEquals(ReceiptTemplate.MAX_CONTENT, template.elements.single().content.length)
    }

    // ------------------------------------------------- the additional information's own block

    private val noteLine = "Note: {{note}}"

    @Test fun anOldDesignGetsANoteBlockUnderTheItemsTable() {
        val design = ReceiptTemplate.fromJson(oldDesign)!!.withNoteBlock(noteLine)
        assertTrue(design.separateNote)
        val table = design.elements.first { it.type == ElementType.ITEMS_TABLE }
        val note = design.elements.single { it.content == noteLine }
        assertTrue(note.y >= table.y + table.height)
        assertEquals(table.width, note.width, 0f)
    }

    @Test fun theNoteBlockGoesAboveTheFooter() {
        val design = ReceiptTemplate(
            elements = listOf(
                block(ElementType.ITEMS_TABLE, id = "t", y = 8f, height = 100f),
                block(id = "f", y = 200f).copy(content = "{{footer}}")
            )
        ).withNoteBlock(noteLine)
        val note = design.elements.single { it.content == noteLine }
        val footer = design.elements.single { it.id == "f" }
        assertEquals(200f, note.y, 0f)
        assertTrue(footer.y >= note.y + note.height)
    }

    @Test fun aDeletedNoteBlockStaysDeleted() {
        val design = ReceiptTemplate.fromJson(oldDesign)!!.withNoteBlock(noteLine)
        val without = design.copy(elements = design.elements.filterNot { it.content == noteLine })
        val reloaded = ReceiptTemplate.fromJson(without.toJson())!!.withNoteBlock(noteLine)
        assertFalse(reloaded.showsNote)
    }

    @Test fun aDesignThatAlreadyShowsTheNoteIsNotGivenAnother() {
        val own = block(id = "n").copy(content = "Info: {{ note }}")
        val design = ReceiptTemplate(elements = listOf(block(ElementType.ITEMS_TABLE, id = "t"), own))
            .withNoteBlock(noteLine)
        assertEquals(2, design.elements.size)
        assertTrue(design.separateNote)
    }

    @Test fun aDesignWithoutAnItemsTableIsLeftAlone() {
        val design = ReceiptTemplate(elements = listOf(block()))
        assertEquals(design, design.withNoteBlock(noteLine))
    }

    // ------------------------------------------------- charge lines on money receipts

    private val chargeLines = listOf("{{charge_label}}||{{charge}}", "Total paid||{{total_paid}}")

    @Test fun aReceiptDesignWithoutAChargeLineGetsOneAboveTheFooter() {
        val footer = block(id = "f", y = 100f).copy(content = "{{footer}}")
        val design = ReceiptTemplate(elements = listOf(block(), footer)).withChargeLines(chargeLines)
        assertEquals(4, design.elements.size)
        val added = design.elements.filter { it.content in chargeLines }
        assertEquals(100f, added.first().y)
        assertTrue(design.elements.first { it.id == "f" }.y >= added.last().y + added.last().height)
    }

    @Test fun aReceiptDesignThatShowsTheChargeIsLeftAlone() {
        val design = ReceiptTemplate(elements = listOf(block().copy(content = "Fee {{charge}}")))
        assertEquals(design, design.withChargeLines(chargeLines))
    }
}
