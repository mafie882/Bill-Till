package com.openpos.app.util

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayOutputStream
import java.io.File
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
object ReportExport {

    private fun xmlEscape(s: String): String = s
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
    fun buildXlsx(sheetName: String, rows: List<List<String>>): ByteArray {
        val sheetXml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            rows.forEachIndexed { r, row ->
                append("<row r=\"${r + 1}\">")
                row.forEachIndexed { c, value ->
                    val ref = "${columnLetter(c)}${r + 1}"
                    append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(value)}</t></is></c>")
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
            |</Types>""".trimMargin()

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            |</Relationships>""".trimMargin()

        val workbookRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            |</Relationships>""".trimMargin()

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
                "xl/worksheets/sheet1.xml" to sheetXml
            )
        )
    }

    /** Builds a .docx with a title paragraph and a bordered table. [rows] includes the header row as rows[0]. */
    fun buildDocx(title: String, rows: List<List<String>>): ByteArray {
        val tableRows = buildString {
            rows.forEachIndexed { r, row ->
                append("<w:tr>")
                row.forEach { value ->
                    val bold = if (r == 0) "<w:rPr><w:b/><w:bCs/></w:rPr>" else "" // bCs: bold for Bangla too
                    append("<w:tc><w:tcPr><w:tcBorders/></w:tcPr><w:p><w:r>$bold<w:t xml:space=\"preserve\">${xmlEscape(value)}</w:t></w:r></w:p></w:tc>")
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
