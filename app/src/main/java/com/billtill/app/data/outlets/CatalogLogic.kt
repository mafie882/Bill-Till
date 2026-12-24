package com.billtill.app.data.outlets

/**
 * The rules for what happens when a main shop's catalog reaches an outlet,
 * and when an outlet's stock movements reach the main shop. Plain Kotlin on
 * small value classes, with no database and no Android types, so they can be
 * checked by unit tests and the database code only has to carry them out.
 */

/** Text compared without caring about case, spacing or surrounding blanks. */
internal fun textKey(text: String?): String? =
    text?.trim()?.replace(Regex("\\s+"), " ")?.lowercase()?.ifEmpty { null }

/** The digits of a phone number, whichever digit script it was typed in; null when too few to mean a number. */
internal fun phoneDigits(phone: String?): String? {
    val digits = phone.orEmpty().mapNotNull { it.digitToIntOrNull() }.joinToString("")
    return if (digits.length >= 6) digits else null
}

/** The same number with or without a country code (01711123456 / +8801711123456). */
internal fun samePhone(a: String, b: String): Boolean =
    a == b || (a.length >= 10 && b.length >= 10 && a.takeLast(10) == b.takeLast(10))

// ------------------------------------------------------------------ products

/**
 * Decides which product on this phone each product of a catalog (or each
 * stock line of an outlet's day file) is.
 *
 * In order: the permanent id, then barcode, then SKU, then name. A weaker
 * key is only used when it points at exactly one product (or exactly one
 * active one), and never when the barcodes (or, for names, the SKUs) of the
 * two products are both filled in and differ: that is two different products
 * that happen to share a name. With [claim] a product here is matched by at
 * most one wanted product, which is what a catalog needs; an outlet's stock
 * lines don't claim, so two lines for one product are both counted.
 */
object ProductMatch {
    class Known(
        val id: Long,
        val uid: String?,
        val name: String,
        val sku: String?,
        val barcode: String?,
        val active: Boolean
    )

    class Wanted(val uid: String?, val name: String?, val sku: String?, val barcode: String?)

    enum class How { UID, BARCODE, SKU, NAME }

    class Link(val wanted: Int, val knownId: Long, val how: How)

    fun link(wanted: List<Wanted>, known: List<Known>, claim: Boolean = true): Map<Int, Link> {
        val result = LinkedHashMap<Int, Link>()
        val taken = HashSet<Long>()

        fun settle(index: Int, how: How, matches: List<Known>) {
            val free = if (claim) matches.filter { it.id !in taken } else matches
            val pick = when {
                free.size == 1 -> free[0]
                free.size > 1 -> free.filter { it.active }.singleOrNull()
                else -> null
            } ?: return
            result[index] = Link(index, pick.id, how)
            if (claim) taken += pick.id
        }

        val byUid = known.filter { !it.uid.isNullOrBlank() }.groupBy { it.uid }
        wanted.forEachIndexed { i, w ->
            if (!w.uid.isNullOrBlank()) byUid[w.uid]?.let { settle(i, How.UID, it) }
        }

        val byBarcode = known.filter { textKey(it.barcode) != null }.groupBy { textKey(it.barcode) }
        wanted.forEachIndexed { i, w ->
            val key = textKey(w.barcode)
            if (i !in result && key != null) byBarcode[key]?.let { settle(i, How.BARCODE, it) }
        }

        val bySku = known.filter { textKey(it.sku) != null }.groupBy { textKey(it.sku) }
        wanted.forEachIndexed { i, w ->
            val key = textKey(w.sku)
            if (i !in result && key != null) {
                bySku[key]?.let { list -> settle(i, How.SKU, list.filter { barcodesAgree(w.barcode, it.barcode) }) }
            }
        }

        val byName = known.filter { textKey(it.name) != null }.groupBy { textKey(it.name) }
        wanted.forEachIndexed { i, w ->
            val key = textKey(w.name)
            if (i !in result && key != null) {
                byName[key]?.let { list ->
                    settle(i, How.NAME, list.filter { barcodesAgree(w.barcode, it.barcode) && skusAgree(w.sku, it.sku) })
                }
            }
        }
        return result
    }

    private fun barcodesAgree(a: String?, b: String?): Boolean {
        val x = textKey(a)
        val y = textKey(b)
        return x == null || y == null || x == y
    }

    private fun skusAgree(a: String?, b: String?): Boolean {
        val x = textKey(a)
        val y = textKey(b)
        return x == null || y == null || x == y
    }

    /**
     * Wanted products whose barcode another active product here already uses
     * (and keeps). A barcode scan must stay unambiguous, so for these the
     * catalog's barcode is not applied: a matched product keeps the barcode
     * it has, a new one gets none. A matched product's own old barcode doesn't
     * count when the catalog gives it a new one, but does when the catalog has
     * none (it keeps it); and of two wanted products with one barcode, only the
     * first gets it.
     */
    fun barcodeConflicts(wanted: List<Wanted>, known: List<Known>, links: Map<Int, Link>): Set<Int> {
        // A product that turns out to keep its own barcode holds it against the
        // whole list, earlier entries included, so go round until no new one does.
        val keeping = HashSet<Int>()
        while (true) {
            val conflicts = conflictsGiven(wanted, known, links, keeping)
            if (!keeping.addAll(conflicts)) return conflicts
        }
    }

    /** One pass over the list; [keeping] are the wanted products already known not to get their barcode. */
    private fun conflictsGiven(
        wanted: List<Wanted>,
        known: List<Known>,
        links: Map<Int, Link>,
        keeping: Set<Int>
    ): Set<Int> {
        val wantedFor = links.values.associate { it.knownId to it.wanted }
        val knownById = known.associateBy { it.id }
        val held = HashSet<String>()
        for (k in known) {
            val key = textKey(k.barcode) ?: continue
            val index = wantedFor[k.id]
            if (index != null && index in keeping) held += key
            else if (k.active && (index == null || textKey(wanted[index].barcode) == null)) held += key
        }
        val conflicts = LinkedHashSet<Int>()
        wanted.forEachIndexed { i, w ->
            val key = textKey(w.barcode) ?: return@forEachIndexed
            if (!held.add(key)) {
                conflicts += i
                // A matched product that can't take the catalog's barcode keeps its own.
                val own = links[i]?.let { knownById[it.knownId] }
                textKey(own?.barcode)?.let { held += it }
            }
        }
        return conflicts
    }
}

// ------------------------------------------------------------------- stock

/**
 * How one shared stock count is kept between the main shop and its outlets
 * without either phone ever talking to the other.
 *
 * The main shop's count is the real one. An outlet sends, with each day file,
 * what its sales, returns, restocks and corrections added to or took off every
 * product that day; the main shop applies that once (see [delta]). The main
 * shop's catalog carries its count and the list of day files it has applied, so
 * an outlet shows "the main shop's count, less what it has done since that the
 * main shop hasn't heard about yet" ([pendingByProduct]).
 */
object SharedStock {
    /** Written on an outlet when its count is set from the catalog. Never sent back. */
    const val REASON_SYNC = "Sync"

    /** Written on the main shop for what an outlet's day file added or took off. Never sent back. */
    const val REASON_OUTLET = "Outlet"

    /** A new product's starting count. History only: it has never been part of the shared count. */
    const val REASON_OPENING = "Opening stock"

    /**
     * Stock history entries that move the shared count. The sync's own entries
     * must not travel again, and opening stock stays on the phone it was typed on.
     */
    fun counts(reason: String): Boolean =
        reason != REASON_SYNC && reason != REASON_OUTLET && reason != REASON_OPENING

    /** The note on an [REASON_OUTLET] entry, which is also how the main shop knows what it has applied. */
    fun outletNote(shopCode: String, day: String): String = "$shopCode $day"

    class Move(val productId: Long, val createdAt: Long, val change: Double, val reason: String)

    /**
     * What this phone did to each product that the main shop hasn't applied:
     * movements that [counts], from day [from] on (the day sharing started),
     * not covered by a day file the main shop has applied. [applied] maps a
     * day to when the file the main shop applied for it was made; a movement
     * is covered when its day is there and it is no later than the file.
     * [missed] maps a day to the products whose lines in that file the main
     * shop did not add (see [missedLines]): those stay pending.
     * [dayOf] turns a time into its yyyy-MM-dd day.
     */
    fun pendingByProduct(
        moves: List<Move>,
        from: String,
        applied: Map<String, Long>,
        missed: Map<String, Set<Long>>,
        dayOf: (Long) -> String
    ): Map<Long, Double> {
        val sums = LinkedHashMap<Long, Double>()
        for (move in moves) {
            if (!counts(move.reason)) continue
            val day = dayOf(move.createdAt)
            if (day < from) continue
            val coveredUntil = applied[day]
            val added = missed[day]?.contains(move.productId) != true
            if (coveredUntil != null && move.createdAt <= coveredUntil && added) continue
            sums[move.productId] = (sums[move.productId] ?: 0.0) + move.change
        }
        return sums
    }

    /** What still has to be added to the main shop's count: the file's total less what earlier files for that day already added. */
    fun delta(netInFile: Double, alreadyApplied: Double): Double {
        val d = netInFile - alreadyApplied
        // A damaged file must never put NaN or Infinity into a stock count.
        return if (!d.isFinite() || kotlin.math.abs(d) < 0.0005) 0.0 else d
    }

    /**
     * Which lines of a day file the main shop's counts do NOT include: they
     * change something, but match no product here ([productIds] is null) or a
     * product that isn't [counted] (doesn't track stock). A line with nothing
     * to add (zero, missing or not a number) is skipped on purpose.
     */
    fun missedLines(nets: List<Double?>, productIds: List<Long?>, counted: Set<Long>): List<Int> =
        nets.indices.filter { i ->
            val net = nets[i]
            val id = productIds[i]
            net != null && net.isFinite() && kotlin.math.abs(net) >= 0.0005 && (id == null || id !in counted)
        }

    /**
     * Whether a stock history entry made at [createdAt] belongs in the day file
     * for [from]..[to] that was made at [madeAt]. One made after [madeAt] is
     * left for the next file: the main shop only counts movements up to that
     * moment as covered.
     */
    fun inDayFile(createdAt: Long, reason: String, from: Long, to: Long, madeAt: Long): Boolean =
        createdAt in from..to && createdAt <= madeAt && counts(reason)

    /** The count an outlet should show: the main shop's count plus its own unreported changes. */
    fun outletCount(mainCount: Double, pending: Double): Double = mainCount + pending

    /** Net change per product over the movements of one day that [counts]; a product with only cancelling movements stays in, at 0. */
    fun netByProduct(moves: List<Move>): Map<Long, Double> {
        val sums = LinkedHashMap<Long, Double>()
        for (move in moves) {
            if (!counts(move.reason)) continue
            sums[move.productId] = (sums[move.productId] ?: 0.0) + move.change
        }
        return sums
    }
}

/**
 * Whether changing this shop's mode or code needs a warning first: once stock is
 * shared, the files and the history are tied to the old code, so a change can
 * count sales twice. A new name alone is harmless.
 */
fun shopChangeNeedsWarning(
    sharingStarted: Boolean,
    oldMode: String,
    oldCode: String,
    newMode: String,
    newCode: String
): Boolean = sharingStarted && (oldMode != newMode || (newMode != "SINGLE" && oldCode != newCode))

// --------------------------------------------------------------- customers

/**
 * Adds the main shop's customers that this phone doesn't have and fills in
 * what is blank on the ones it does. Nothing already written is changed, and
 * nothing is deleted.
 *
 * A customer is the same one when the phone numbers match (digits only), or,
 * when the catalog's customer has no phone, when the name is the same and
 * only one customer here has it. A customer with a phone and no number match
 * is still the same as a same-named one here that has no phone yet, if there
 * is exactly one.
 */
object CustomerMerge {
    class Known(val id: Long, val name: String, val phone: String?, val email: String?, val note: String?)

    class Wanted(val name: String, val phone: String?, val email: String?, val note: String?)

    /** What to write into an existing customer; a null field is left alone. */
    class Fill(val knownId: Long, val phone: String?, val email: String?, val note: String?)

    class Plan(val add: List<Wanted>, val fill: List<Fill>, val same: Int)

    private class Entry(
        val id: Long,
        val name: String,
        var phone: String?,
        var email: String?,
        var note: String?
    ) {
        val originalPhone = phone
        val originalEmail = email
        val originalNote = note
    }

    fun plan(wanted: List<Wanted>, known: List<Known>): Plan {
        val existing = known.map { Entry(it.id, it.name, it.phone.blankToNull(), it.email.blankToNull(), it.note.blankToNull()) }
        val added = mutableListOf<Entry>()
        var same = 0

        for (w in wanted) {
            if (textKey(w.name) == null) continue
            val phone = w.phone.blankToNull()
            val key = phoneDigits(phone)
            val all = existing + added
            val byPhone = if (key != null) all.firstOrNull { e -> phoneDigits(e.phone)?.let { samePhone(it, key) } == true } else null
            val byName = all.filter { textKey(it.name) == textKey(w.name) }
            val match = byPhone ?: if (key == null) {
                byName.singleOrNull()
            } else {
                byName.filter { phoneDigits(it.phone) == null }.singleOrNull()
            }

            if (match == null) {
                added += Entry(0, w.name.trim(), phone, w.email.blankToNull(), w.note.blankToNull())
                continue
            }
            var changed = false
            if (match.phone == null && phone != null) { match.phone = phone; changed = true }
            if (match.email == null && !w.email.isNullOrBlank()) { match.email = w.email.trim(); changed = true }
            if (match.note == null && !w.note.isNullOrBlank()) { match.note = w.note.trim(); changed = true }
            if (!changed) same++
        }

        val fills = existing.mapNotNull { e ->
            val phone = if (e.phone != e.originalPhone) e.phone else null
            val email = if (e.email != e.originalEmail) e.email else null
            val note = if (e.note != e.originalNote) e.note else null
            if (phone == null && email == null && note == null) null else Fill(e.id, phone, email, note)
        }
        return Plan(
            add = added.map { Wanted(it.name, it.phone, it.email, it.note) },
            fill = fills,
            same = same
        )
    }

    private fun String?.blankToNull(): String? = this?.trim()?.ifEmpty { null }
}

// ------------------------------------------------------------------- staff

/**
 * Adds the main shop's staff accounts to this phone and updates the ones with
 * the same name. Staff only on this phone are kept as they are.
 *
 * An account is skipped (and counted, so the owner is told) when its PIN is
 * shorter than 4 characters or already belongs to a different account here,
 * or when changing it would leave the PIN lock on with no active admin: only
 * an admin PIN opens Settings, the one place to turn the lock off.
 */
object StaffMerge {
    class Known(val id: Long, val name: String, val pin: String, val role: String, val active: Boolean, val permissions: String)

    class Wanted(val name: String, val pin: String, val role: String, val active: Boolean, val permissions: String)

    enum class Skip { BAD_PIN, PIN_TAKEN, LAST_ADMIN }

    class Skipped(val name: String, val why: Skip)

    class Plan(
        val add: List<Wanted>,
        val update: List<Pair<Long, Wanted>>,
        val unchanged: Int,
        val skipped: List<Skipped>
    )

    const val MIN_PIN = 4

    private class Entry(
        val id: Long,
        var name: String,
        var pin: String,
        var role: String,
        var active: Boolean,
        var permissions: String
    ) {
        fun isActiveAdmin() = active && role == "ADMIN"
    }

    fun plan(wanted: List<Wanted>, known: List<Known>, pinLockOn: Boolean): Plan {
        val working = known.map { Entry(it.id, it.name, it.pin, it.role, it.active, it.permissions) }.toMutableList()
        val add = mutableListOf<Wanted>()
        val update = LinkedHashMap<Long, Wanted>()
        val skipped = mutableListOf<Skipped>()
        var unchanged = 0

        for (w0 in wanted) {
            val key = textKey(w0.name) ?: continue
            val w = Wanted(w0.name.trim(), w0.pin, if (w0.role == "ADMIN") "ADMIN" else "CASHIER", w0.active, w0.permissions)
            if (w.pin.length < MIN_PIN) { skipped += Skipped(w.name, Skip.BAD_PIN); continue }
            val match = working.firstOrNull { textKey(it.name) == key }
            if (working.any { it !== match && it.pin == w.pin }) { skipped += Skipped(w.name, Skip.PIN_TAKEN); continue }

            if (match == null) {
                val entry = Entry(0, w.name, w.pin, w.role, w.active, w.permissions)
                working += entry
                add += w
                continue
            }
            if (match.pin == w.pin && match.role == w.role && match.active == w.active && match.permissions == w.permissions) {
                unchanged++
                continue
            }
            val staysAdmin = w.active && w.role == "ADMIN"
            if (pinLockOn && match.isActiveAdmin() && !staysAdmin && working.none { it !== match && it.isActiveAdmin() }) {
                skipped += Skipped(w.name, Skip.LAST_ADMIN)
                continue
            }
            match.pin = w.pin
            match.role = w.role
            match.active = w.active
            match.permissions = w.permissions
            if (match.id == 0L) {
                // An account added earlier in this same list: the later entry wins.
                val i = add.indexOfFirst { textKey(it.name) == key }
                if (i >= 0) add[i] = w
            } else {
                update[match.id] = w
            }
        }
        return Plan(add, update.map { it.key to it.value }, unchanged, skipped)
    }
}
