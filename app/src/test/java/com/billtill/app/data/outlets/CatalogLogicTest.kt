package com.billtill.app.data.outlets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks the rules in CatalogLogic.kt: which product is which, how the shared
 * stock count is kept, and how customers and staff are merged. Plain JVM tests:
 * no database, no Android.
 */
class CatalogLogicTest {

    private fun known(
        id: Long,
        name: String,
        uid: String? = null,
        sku: String? = null,
        barcode: String? = null,
        active: Boolean = true
    ) = ProductMatch.Known(id, uid, name, sku, barcode, active)

    private fun wanted(name: String, uid: String? = null, sku: String? = null, barcode: String? = null) =
        ProductMatch.Wanted(uid, name, sku, barcode)

    // ------------------------------------------------------------ products

    @Test fun uidMatchesEvenWhenRenamed() {
        val links = ProductMatch.link(listOf(wanted("Basmati Rice", uid = "u1")), listOf(known(1, "Rice", uid = "u1")))
        assertEquals(1L, links.getValue(0).knownId)
        assertEquals(ProductMatch.How.UID, links.getValue(0).how)
    }

    @Test fun fallsBackToBarcodeThenSkuThenName() {
        val byBarcode = ProductMatch.link(listOf(wanted("New", uid = "u9", barcode = "123")), listOf(known(1, "Old", uid = "x", barcode = "123")))
        assertEquals(ProductMatch.How.BARCODE, byBarcode.getValue(0).how)

        val bySku = ProductMatch.link(listOf(wanted("B", sku = " s-1 ")), listOf(known(1, "A", sku = "S-1")))
        assertEquals(ProductMatch.How.SKU, bySku.getValue(0).how)

        val byName = ProductMatch.link(listOf(wanted("sugar 1kg")), listOf(known(1, "Sugar   1KG")))
        assertEquals(ProductMatch.How.NAME, byName.getValue(0).how)
    }

    @Test fun sameNameButDifferentBarcodesAreDifferentProducts() {
        val links = ProductMatch.link(listOf(wanted("Rice", barcode = "222")), listOf(known(1, "Rice", barcode = "111")))
        assertTrue(links.isEmpty())
    }

    @Test fun oneProductHereIsMatchedByOnlyOneWantedProduct() {
        val links = ProductMatch.link(listOf(wanted("Rice"), wanted("Rice")), listOf(known(1, "Rice")))
        assertEquals(setOf(0), links.keys)
    }

    @Test fun stockLinesDoNotClaimSoTwoLinesForOneProductBothMatch() {
        val links = ProductMatch.link(listOf(wanted("Rice"), wanted("Rice")), listOf(known(1, "Rice")), claim = false)
        assertEquals(setOf(0, 1), links.keys)
    }

    @Test fun ambiguousNameIsNotGuessedUnlessOnlyOneIsActive() {
        val two = ProductMatch.link(listOf(wanted("Rice")), listOf(known(1, "Rice"), known(2, "Rice")))
        assertTrue(two.isEmpty())
        val oneActive = ProductMatch.link(listOf(wanted("Rice")), listOf(known(1, "Rice"), known(2, "Rice", active = false)))
        assertEquals(1L, oneActive.getValue(0).knownId)
    }

    @Test fun barcodeHeldByAnotherProductIsAConflict() {
        val k = listOf(known(1, "Other", barcode = "999"))
        val w = listOf(wanted("New", barcode = "999"))
        assertEquals(setOf(0), ProductMatch.barcodeConflicts(w, k, emptyMap()))
    }

    @Test fun aMatchedProductKeepingItsBarcodeStillHoldsIt() {
        val k = listOf(known(1, "Other", uid = "uo", barcode = "999"), known(2, "Rice", uid = "u2"))
        val w = listOf(wanted("Other", uid = "uo"), wanted("Rice", uid = "u2", barcode = "999"))
        assertEquals(setOf(1), ProductMatch.barcodeConflicts(w, k, ProductMatch.link(w, k)))
    }

    @Test fun aMatchedProductsOwnOldBarcodeIsNotAConflict() {
        val k = listOf(known(1, "Rice", uid = "u1", barcode = "111"))
        val w = listOf(wanted("Rice", uid = "u1", barcode = "222"))
        assertTrue(ProductMatch.barcodeConflicts(w, k, ProductMatch.link(w, k)).isEmpty())
    }

    @Test fun ofTwoWantedWithOneBarcodeOnlyTheFirstGetsIt() {
        val w = listOf(wanted("A", barcode = "5"), wanted("B", barcode = "5"))
        assertEquals(setOf(1), ProductMatch.barcodeConflicts(w, emptyList(), emptyMap()))
    }

    @Test fun anInactiveProductDoesNotHoldItsBarcode() {
        val k = listOf(known(1, "Old", barcode = "5", active = false))
        val w = listOf(wanted("New", barcode = "5"))
        assertTrue(ProductMatch.barcodeConflicts(w, k, emptyMap()).isEmpty())
    }

    @Test fun aBarcodeKeptByALaterProductIsNotGivenToAnEarlierOne() {
        val k = listOf(known(1, "Other", barcode = "222"), known(2, "Rice", uid = "u2", barcode = "111"))
        val w = listOf(wanted("New", barcode = "111"), wanted("Rice", uid = "u2", barcode = "222"))
        assertEquals(setOf(0, 1), ProductMatch.barcodeConflicts(w, k, ProductMatch.link(w, k)))
    }

    // --------------------------------------------------------------- stock

    @Test fun syncAndOutletEntriesNeverTravel() {
        assertTrue(SharedStock.counts("Sale"))
        assertTrue(SharedStock.counts("Restock"))
        assertTrue(SharedStock.counts("Adjustment"))
        assertTrue(!SharedStock.counts(SharedStock.REASON_SYNC))
        assertTrue(!SharedStock.counts(SharedStock.REASON_OUTLET))
    }

    @Test fun pendingIsWhatTheMainShopHasNotAppliedSinceSharingStarted() {
        val dayOf = { t: Long -> if (t < 1000) "2026-12-16" else if (t < 2000) "2026-12-17" else "2026-12-18" }
        val moves = listOf(
            SharedStock.Move(1, 500, -2.0, "Sale"),     // before sharing started
            SharedStock.Move(1, 1100, -3.0, "Sale"),    // covered by the applied file
            SharedStock.Move(1, 1300, -1.0, "Sale"),    // made after that file
            SharedStock.Move(2, 2100, -4.0, "Sale"),    // a day nothing was applied for
            SharedStock.Move(2, 2200, 9.0, "Sync"),     // the sync's own entry
            SharedStock.Move(2, 2300, 6.0, "Outlet")    // likewise
        )
        val pending = SharedStock.pendingByProduct(moves, "2026-12-17", mapOf("2026-12-17" to 1200L), emptyMap(), dayOf)
        assertEquals(mapOf(1L to -1.0, 2L to -4.0), pending)
    }

    @Test fun deltaAddsOnlyWhatWasNotAddedYet() {
        assertEquals(-3.0, SharedStock.delta(-3.0, 0.0), 1e-9)
        assertEquals(0.0, SharedStock.delta(-3.0, -3.0), 1e-9)
        assertEquals(-2.0, SharedStock.delta(-5.0, -3.0), 1e-9)
        assertEquals(0.0, SharedStock.delta(1.0, 1.0004), 1e-9)
    }

    @Test fun outletCountIsTheMainCountPlusItsOwnUnreportedChanges() {
        assertEquals(7.0, SharedStock.outletCount(10.0, -3.0), 1e-9)
    }

    @Test fun netByProductKeepsCancellingMovementsAtZeroAndSkipsSyncOnly() {
        val net = SharedStock.netByProduct(
            listOf(
                SharedStock.Move(1, 1, -2.0, "Sale"),
                SharedStock.Move(1, 2, 2.0, "Void"),
                SharedStock.Move(3, 3, 5.0, "Sync")
            )
        )
        assertEquals(mapOf(1L to 0.0), net)
    }

    private val realDay = { t: Long -> OutletDays.dayString(t) }
    private val start17 = OutletDays.startOf("2026-12-17")!!
    private val end17 = OutletDays.endOf("2026-12-17")!!

    @Test fun pendingDayBoundaries() {
        val moves = listOf(
            SharedStock.Move(1, start17 - 1, -1.0, "Sale"),  // last moment of the day before sharing
            SharedStock.Move(2, start17, -2.0, "Sale"),      // first moment of the first day
            SharedStock.Move(3, end17, -3.0, "Sale"),        // last moment of that day
            SharedStock.Move(4, end17 + 1, -4.0, "Sale")     // next day: that file doesn't cover it
        )
        val none = SharedStock.pendingByProduct(moves, "2026-12-17", emptyMap(), emptyMap(), realDay)
        assertEquals(mapOf(2L to -2.0, 3L to -3.0, 4L to -4.0), none)
        val applied = mapOf("2026-12-17" to end17 + 5000)
        val after = SharedStock.pendingByProduct(moves, "2026-12-17", applied, emptyMap(), realDay)
        assertEquals(mapOf(4L to -4.0), after)
    }

    @Test fun aMovementAtTheFilesOwnMomentIsCoveredAndOneAfterIsNot() {
        val moves = listOf(
            SharedStock.Move(1, start17 + 100, -1.0, "Sale"),
            SharedStock.Move(2, start17 + 101, -1.0, "Sale")
        )
        val pending = SharedStock.pendingByProduct(moves, "2026-12-17", mapOf("2026-12-17" to start17 + 100), emptyMap(), realDay)
        assertEquals(mapOf(2L to -1.0), pending)
    }

    @Test fun aLineTheMainShopLeftOutStaysPendingWhileTheRestOfTheFileIsCovered() {
        val moves = listOf(
            SharedStock.Move(1, start17 + 10, -2.0, "Sale"),
            SharedStock.Move(2, start17 + 20, -5.0, "Sale")
        )
        val pending = SharedStock.pendingByProduct(
            moves, "2026-12-17", mapOf("2026-12-17" to end17), mapOf("2026-12-17" to setOf(2L)), realDay
        )
        assertEquals(mapOf(2L to -5.0), pending)
    }

    @Test fun missedLinesAreUnlinkedOrUncountedOnesThatChangeSomething() {
        val nets = listOf(-1.0, -1.0, -1.0, 0.0, null, Double.NaN)
        val ids = listOf(1L, null, 2L, null, null, null)
        assertEquals(listOf(1, 2), SharedStock.missedLines(nets, ids, setOf(1L)))
    }

    @Test fun deltaIgnoresNumbersThatAreNotFinite() {
        assertEquals(0.0, SharedStock.delta(Double.NaN, 1.0), 0.0)
        assertEquals(0.0, SharedStock.delta(Double.POSITIVE_INFINITY, 0.0), 0.0)
        assertEquals(0.0, SharedStock.delta(1.0, Double.NEGATIVE_INFINITY), 0.0)
    }

    @Test fun aDayFileHoldsOnlyWhatHappenedByTheTimeItWasMade() {
        val madeAt = start17 + 1000
        assertTrue(SharedStock.inDayFile(madeAt, "Sale", start17, end17, madeAt))
        assertTrue(!SharedStock.inDayFile(madeAt + 1, "Sale", start17, end17, madeAt))
        assertTrue(!SharedStock.inDayFile(start17 - 1, "Sale", start17, end17, madeAt))
        assertTrue(!SharedStock.inDayFile(madeAt, SharedStock.REASON_SYNC, start17, end17, madeAt))
    }

    @Test fun aShopChangeWarnsOnlyOnceStockIsShared() {
        assertTrue(!shopChangeNeedsWarning(false, "MAIN", "A1", "OUTLET", "B2"))
        assertTrue(shopChangeNeedsWarning(true, "OUTLET", "OUT1", "OUTLET", "OUT2"))
        assertTrue(shopChangeNeedsWarning(true, "OUTLET", "OUT1", "SINGLE", ""))
        assertTrue(!shopChangeNeedsWarning(true, "MAIN", "MAIN", "MAIN", "MAIN"))
        assertTrue(!shopChangeNeedsWarning(true, "SINGLE", "", "SINGLE", "XY"))
    }

    // ----------------------------------------------------------- customers

    private fun cKnown(id: Long, name: String, phone: String? = null, email: String? = null, note: String? = null) =
        CustomerMerge.Known(id, name, phone, email, note)

    private fun cWanted(name: String, phone: String? = null, email: String? = null, note: String? = null) =
        CustomerMerge.Wanted(name, phone, email, note)

    @Test fun customerMatchedByPhoneDigitsWithOrWithoutCountryCode() {
        val plan = CustomerMerge.plan(
            listOf(cWanted("Rahim Uddin", "+880 1711 123456", "r@x.com")),
            listOf(cKnown(1, "Rahim", "01711-123456"))
        )
        assertEquals(0, plan.add.size)
        assertEquals(1, plan.fill.size)
        assertEquals("r@x.com", plan.fill[0].email)
        assertNull(plan.fill[0].phone)
    }

    @Test fun banglaDigitsInAPhoneNumberMatch() {
        val plan = CustomerMerge.plan(
            listOf(cWanted("Rahim", "০১৭১১১২৩৪৫৬")),
            listOf(cKnown(1, "Rahim", "01711123456"))
        )
        assertEquals(0, plan.add.size)
        assertEquals(1, plan.same)
    }

    @Test fun existingValuesAreNeverOverwritten() {
        val plan = CustomerMerge.plan(
            listOf(cWanted("Rahim", "01711123456", "new@x.com", "new note")),
            listOf(cKnown(1, "Rahim", "01711123456", "old@x.com", "old note"))
        )
        assertEquals(0, plan.fill.size)
        assertEquals(1, plan.same)
    }

    @Test fun aNameOnlyCustomerMatchesOnlyWhenTheNameIsUnique() {
        val unique = CustomerMerge.plan(listOf(cWanted("karim")), listOf(cKnown(2, "Karim")))
        assertEquals(0, unique.add.size)
        val twice = CustomerMerge.plan(listOf(cWanted("Ali")), listOf(cKnown(1, "Ali"), cKnown(2, "Ali")))
        assertEquals(1, twice.add.size)
    }

    @Test fun aCustomerWithAPhoneFillsTheSameNamedOneThatHasNone() {
        val plan = CustomerMerge.plan(listOf(cWanted("Karim", "01811000000")), listOf(cKnown(2, "Karim")))
        assertEquals(0, plan.add.size)
        assertEquals("01811000000", plan.fill.single().phone)
    }

    @Test fun duplicatesInTheCatalogAreAddedOnce() {
        val plan = CustomerMerge.plan(
            listOf(cWanted("Nasir", "01999000000"), cWanted("Nasir", "01999000000", "n@x.com")),
            emptyList()
        )
        assertEquals(1, plan.add.size)
        assertEquals("n@x.com", plan.add[0].email)
    }

    // --------------------------------------------------------------- staff

    private fun sKnown(id: Long, name: String, pin: String, role: String = "CASHIER", active: Boolean = true, perms: String = "") =
        StaffMerge.Known(id, name, pin, role, active, perms)

    private fun sWanted(name: String, pin: String, role: String = "CASHIER", active: Boolean = true, perms: String = "") =
        StaffMerge.Wanted(name, pin, role, active, perms)

    private val owner = sKnown(1, "Owner", "1234", "ADMIN")
    private val sumi = sKnown(2, "Sumi", "5555")

    @Test fun newStaffAreAddedAndSameNamedOnesUpdatedIgnoringCase() {
        val plan = StaffMerge.plan(
            listOf(sWanted("Rina", "7777", perms = "VIEW_REPORTS"), sWanted("sumi", "5555", perms = "RESTOCK")),
            listOf(owner, sumi),
            pinLockOn = true
        )
        assertEquals(listOf("Rina"), plan.add.map { it.name })
        assertEquals(listOf(2L), plan.update.map { it.first })
        assertEquals("RESTOCK", plan.update.single().second.permissions)
    }

    @Test fun anIdenticalAccountIsUnchanged() {
        val plan = StaffMerge.plan(listOf(sWanted("Sumi", "5555")), listOf(owner, sumi), pinLockOn = true)
        assertEquals(1, plan.unchanged)
        assertTrue(plan.add.isEmpty() && plan.update.isEmpty() && plan.skipped.isEmpty())
    }

    @Test fun aShortPinOrOneAlreadyTakenIsSkipped() {
        val plan = StaffMerge.plan(
            listOf(sWanted("Rina", "12"), sWanted("Tuli", "1234"), sWanted("Mina", "7777"), sWanted("Lina", "7777")),
            listOf(owner, sumi),
            pinLockOn = false
        )
        assertEquals(listOf("Mina"), plan.add.map { it.name })
        assertEquals(
            listOf(
                "Rina" to StaffMerge.Skip.BAD_PIN,
                "Tuli" to StaffMerge.Skip.PIN_TAKEN,
                "Lina" to StaffMerge.Skip.PIN_TAKEN
            ),
            plan.skipped.map { it.name to it.why }
        )
    }

    @Test fun theLastAdminIsNeverDemotedWhileThePinLockIsOn() {
        val demote = listOf(sWanted("Owner", "1234", role = "CASHIER"))
        val locked = StaffMerge.plan(demote, listOf(owner, sumi), pinLockOn = true)
        assertEquals(StaffMerge.Skip.LAST_ADMIN, locked.skipped.single().why)
        assertTrue(locked.update.isEmpty())

        val unlocked = StaffMerge.plan(demote, listOf(owner, sumi), pinLockOn = false)
        assertEquals(1, unlocked.update.size)

        val another = sKnown(3, "Second", "9999", "ADMIN")
        val withAnother = StaffMerge.plan(demote, listOf(owner, another), pinLockOn = true)
        assertEquals(1, withAnother.update.size)
    }
}
