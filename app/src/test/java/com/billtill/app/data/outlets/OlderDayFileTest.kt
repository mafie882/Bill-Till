package com.billtill.app.data.outlets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OlderDayFileTest {
    /** A file from an older outlet: no item unit, no isPaid, no movements or stock. */
    @Test fun missingFieldsKeepTheirDefaults() {
        val file = parseOutletDayFile(
            """{"kind":"billtill-outlet-day","formatVersion":1,"shopCode":"OUT1","day":"2026-12-01",
                "sales":[{"sale":{"id":1,"invoiceNo":"OUT1-000001-100","createdAt":1,"subTotal":10,"total":10,"amountPaid":10},
                          "items":[{"saleId":1,"productName":"Rod","quantity":1,"unitPrice":10}]},null]}"""
        )!!
        val line = file.sales!!.single()
        assertNotNull(line.items!!.single().unit)
        assertEquals(true, line.sale!!.isPaid)
        assertNull(file.movements)
        assertNull(file.stock)
    }
}
