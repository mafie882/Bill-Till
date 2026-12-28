package com.billtill.app.util

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Hand-rolled, dependency-free writers for a minimal but genuinely valid
 * .xlsx (Excel) and .docx (Word) file — both formats are really just a
 * zip of a few small XML files, so there's no need to pull in a heavy
 * library like Apache POI (which doesn't play well on Android anyway).
 *
 * "Security" is handled separately by wrapping the finished file in an
 * AES-256 password-protected zip via zip4j — the content itself isn't
 * natively encrypted, but nobody can open it without the password.
 */
/**
 * One cell of an export. [text] is what Word shows (and what Excel shows for a
 * cell without a [number]). A [number] is saved in the Excel file as a real
 * number, so the column can be added up, sorted and charted instead of being
 * text that only looks like an amount.
 */
data class ReportCell(val text: String, val number: Double? = null)

object ReportExport {

    private fun xmlEscape(s: String): String = s
        // XML has no way to hold these, and one in a name would spoil the whole file.
        .filter { it == '\t' || it == '\n' || it == '\r' || (it >= ' ' && it != '\uFFFE' && it != '\uFFFF') }
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun columnLetter(indexZeroBased: Int): String {
        var n = indexZeroBased
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
            if (n < 0) break
        }
        return sb.toString()
    }

    private fun zip(entries: Map<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    /** Builds a single-sheet .xlsx. [rows] includes the header row as rows[0]. */
    fun buildXlsx(sheetName: String, rows: List<List<ReportCell>>): ByteArray {
        val sheetXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            rows.forEachIndexed { r, row ->
                append("<row r=\"${r + 1}\">")
                row.forEachIndexed { c, cell ->
                    val ref = "${columnLetter(c)}${r + 1}"
                    val number = cell.number
                    if (number != null && number.isFinite()) {
                        // To whole paisa first, so a tiny negative can't show as -0.00.
                        val money = Math.round(number * 100.0) / 100.0
                        // s="1" is the 1,234.50 style from styles.xml below.
                        append("<c r=\"$ref\" s=\"1\"><v>${String.format(Locale.US, "%.2f", money)}</v></c>")
                    } else {
                        append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(cell.text)}</t></is></c>")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            |<Default Extension="xml" ContentType="application/xml"/>
            |<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
            |<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            |<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
            |</Types>""".trimMargin()

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            |</Relationships>""".trimMargin()

        val workbookRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            |<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
            |</Relationships>""".trimMargin()

        // Style 0 is plain; style 1 shows a number as 1,234.50 (Excel's built-in format 4).
        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            |<fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
            |<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
            |<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
            |<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
            |<cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>
            |<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
            |</styleSheet>""".trimMargin()

        val workbook = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
            |<sheets><sheet name="${xmlEscape(sheetName)}" sheetId="1" r:id="rId1"/></sheets>
            |</workbook>""".trimMargin()

        return zip(
            mapOf(
                "[Content_Types].xml" to contentTypes,
                "_rels/.rels" to rootRels,
                "xl/workbook.xml" to workbook,
                "xl/_rels/workbook.xml.rels" to workbookRels,
                "xl/styles.xml" to styles,
                "xl/worksheets/sheet1.xml" to sheetXml
            )
        )
    }

    /** Builds a .docx with a title paragraph and a bordered table. [rows] includes the header row as rows[0]. */
    fun buildDocx(title: String, rows: List<List<ReportCell>>): ByteArray {
        val tableRows = buildString {
            rows.forEachIndexed { r, row ->
                append("<w:tr>")
                row.forEach { cell ->
                    val bold = if (r == 0) "<w:rPr><w:b/><w:bCs/></w:rPr>" else "" // bCs: bold for Bangla too
                    append("<w:tc><w:tcPr><w:tcBorders/></w:tcPr><w:p><w:r>$bold<w:t xml:space=\"preserve\">${xmlEscape(cell.text)}</w:t></w:r></w:p></w:tc>")
                }
                append("</w:tr>")
            }
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
            |<w:body>
            |<w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:b/><w:bCs/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr><w:t>${xmlEscape(title)}</w:t></w:r></w:p>
            |<w:p/>
            |<w:tbl>
            |<w:tblPr><w:tblW w:w="0" w:type="auto"/><w:tblBorders>
            |<w:top w:val="single" w:sz="4"/><w:left w:val="single" w:sz="4"/><w:bottom w:val="single" w:sz="4"/>
            |<w:right w:val="single" w:sz="4"/><w:insideH w:val="single" w:sz="4"/><w:insideV w:val="single" w:sz="4"/>
            |</w:tblBorders></w:tblPr>
            |$tableRows
            |</w:tbl>
            |<w:sectPr><w:pgSz w:orient="landscape" w:w="15840" w:h="12240"/></w:sectPr>
            |</w:body>
            |</w:document>""".trimMargin()

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            |<Default Extension="xml" ContentType="application/xml"/>
            |<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            |</Types>""".trimMargin()

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
            |</Relationships>""".trimMargin()

        return zip(
            mapOf(
                "[Content_Types].xml" to contentTypes,
                "_rels/.rels" to rootRels,
                "word/document.xml" to documentXml
            )
        )
    }

    /**
     * Writes [content] into an AES-256 password-protected zip at [outputFile]
     * (so e.g. "report.xlsx" becomes "report.xlsx.zip", unreadable without
     * the password). [innerFileName] is the name the file will have once
     * someone extracts it.
     */
    fun writePasswordProtectedZip(outputFile: File, innerFileName: String, content: ByteArray, password: String) {
        if (outputFile.exists()) outputFile.delete()
        val tempInner = File(outputFile.parentFile, innerFileName)
        tempInner.writeBytes(content)
        try {
            val zipFile = ZipFile(outputFile, password.toCharArray())
            val params = ZipParameters().apply {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
            zipFile.addFile(tempInner, params)
        } finally {
            tempInner.delete()
        }
    }
}
