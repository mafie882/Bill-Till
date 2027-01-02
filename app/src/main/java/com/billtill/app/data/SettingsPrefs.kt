package com.billtill.app.data

import android.content.Context
import android.content.SharedPreferences
import com.billtill.app.R
import com.billtill.app.i18n.AppLanguage
import com.billtill.app.i18n.BillLanguage
import com.billtill.app.i18n.docStr
import com.billtill.app.ui.theme.AccentPreset
import com.billtill.app.ui.theme.ThemeMode
import com.billtill.app.ui.theme.CornerStyle
import com.billtill.app.ui.theme.TextSize
import com.billtill.app.ui.theme.NicknameSize
import com.billtill.app.ui.theme.ThemeState

/**
 * A handful of local app preferences — plain SharedPreferences, never
 * synced anywhere. Staff PIN lock is off by default: most small shops
 * running this app are a single person and don't need it.
 */
object SettingsPrefs {
    private const val PREFS_NAME = "billtill_settings"
    private const val KEY_REQUIRE_STAFF_PIN = "require_staff_pin"
    private const val KEY_CURRENCY_SYMBOL = "currency_symbol"
    private const val KEY_BUSINESS_NAME = "business_name"
    private const val KEY_BUSINESS_ADDRESS = "business_address"
    private const val KEY_BUSINESS_PHONE = "business_phone"
    private const val KEY_BANK_NAMES = "bank_names"
    private const val KEY_MOBILE_NAMES = "mobile_names"
    private const val KEY_CUSTOM_METHODS = "custom_payment_methods"
    private const val KEY_HIDDEN_METHODS = "hidden_payment_methods"
    private const val KEY_CHARGE_NAMES = "charge_names"
    private const val KEY_PAYMENT_RATES = "payment_rates"
    private const val KEY_PAPER_WIDTH_MM = "paper_width_mm"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_ACCENT_PRESET = "accent_preset"
    private const val KEY_PURE_BLACK = "theme_pure_black"
    private const val KEY_HIGH_CONTRAST = "theme_high_contrast"
    private const val KEY_TEXT_SIZE = "text_size"
    private const val KEY_CORNER_STYLE = "corner_style"
    private const val KEY_NICKNAME_SIZE = "nickname_size"
    private const val KEY_BUSINESS_LOGO_PATH = "business_logo_path"
    private const val KEY_FOOTER_MESSAGE = "footer_message"
    private const val KEY_SHOW_STAFF_NAME = "show_staff_name_on_bill"
    private const val KEY_SHOW_AMOUNT_IN_WORDS = "show_amount_in_words_on_bill"
    private const val KEY_ASK_QUANTITY = "ask_quantity_for_measured"
    private const val KEY_SHOW_ITEM_NOTES = "show_item_notes_on_bill"
    private const val KEY_SHOW_CUSTOMER_NAME = "show_customer_name_on_bill"
    private const val KEY_SHOW_BUSINESS_ADDRESS = "show_business_address_on_bill"
    private const val KEY_SHOW_BUSINESS_PHONE = "show_business_phone_on_bill"
    private const val KEY_BILL_FONT_SIZE = "bill_font_size"
    private const val KEY_BILL_FIELD_ORDER = "bill_field_order"
    private const val KEY_RECOVERY_CODE_HASH = "recovery_code_hash"
    private const val KEY_SHOP_MODE = "shop_mode"
    private const val KEY_SHOP_CODE = "shop_code"
    private const val KEY_SHOP_NAME = "shop_name"
    private const val KEY_STOCK_SHARE_FROM = "stock_share_from"
    private const val KEY_CATALOG_IMPORTED_AT = "catalog_imported_at"
    private const val KEY_RECEIPT_TEMPLATE = "receipt_template"
    private const val KEY_SAVED_DESIGNS = "receipt_saved_designs"
    private const val KEY_APP_LANGUAGE = "app_language"
    private const val KEY_BILL_LANGUAGE = "bill_language"
    /** What older versions stored for "no footer of my own". */
    private const val OLD_DEFAULT_FOOTER = "Thank you!"

    /** The default order of the reorderable header fields on a bill. */
    val defaultBillFieldOrder = listOf("ADDRESS", "PHONE", "CUSTOMER", "STAFF")

    private val defaultBankNames = listOf(
        "DBBL", "PBL", "BRAC Bank", "IBBL", "Sonali Bank", "City Bank"
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Whether offers are applied to carts. Off until the owner switches it on. */
    fun offersEnabled(context: Context): Boolean = prefs(context).getBoolean("offers_enabled", false)

    fun setOffersEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("offers_enabled", value).apply()
    }

    fun requireStaffPin(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REQUIRE_STAFF_PIN, false)

    fun setRequireStaffPin(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_REQUIRE_STAFF_PIN, value).apply()
    }

    // --- Language (see i18n.Lang); call Lang.refresh() after changing either ---
    fun appLanguage(context: Context): AppLanguage {
        val tag = prefs(context).getString(KEY_APP_LANGUAGE, "")
        return AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.PHONE
    }

    fun setAppLanguage(context: Context, language: AppLanguage) {
        prefs(context).edit().putString(KEY_APP_LANGUAGE, language.tag).apply()
    }

    fun billLanguage(context: Context): BillLanguage {
        val tag = prefs(context).getString(KEY_BILL_LANGUAGE, "")
        return BillLanguage.entries.firstOrNull { it.tag == tag } ?: BillLanguage.SAME_AS_APP
    }

    fun setBillLanguage(context: Context, language: BillLanguage) {
        prefs(context).edit().putString(KEY_BILL_LANGUAGE, language.tag).apply()
    }

    // --- Which shop this phone is (see ShopIdentity) ---
    fun shopMode(context: Context): String = prefs(context).getString(KEY_SHOP_MODE, "SINGLE") ?: "SINGLE"
    fun shopCode(context: Context): String = prefs(context).getString(KEY_SHOP_CODE, "") ?: ""
    fun shopName(context: Context): String = prefs(context).getString(KEY_SHOP_NAME, "") ?: ""

    fun setShop(context: Context, mode: String, code: String, name: String) {
        prefs(context).edit()
            .putString(KEY_SHOP_MODE, mode)
            .putString(KEY_SHOP_CODE, code)
            .putString(KEY_SHOP_NAME, name)
            .apply()
    }

    // --- Catalog sync between the main shop and its outlets (see CatalogSync) ---

    /**
     * On the main shop: the first day (yyyy-MM-dd) a catalog with stock was
     * sent. From that day the outlets' day files add to and take off the
     * main shop's count. Null until a catalog with stock has been made.
     */
    fun stockShareFrom(context: Context): String? =
        prefs(context).getString(KEY_STOCK_SHARE_FROM, null)?.takeIf { it.isNotBlank() }

    fun setStockShareFrom(context: Context, day: String?) {
        prefs(context).edit().putString(KEY_STOCK_SHARE_FROM, day).apply()
    }

    /** On an outlet: when the newest catalog it took was made (the sender's clock), or 0. */
    fun catalogImportedAt(context: Context): Long = prefs(context).getLong(KEY_CATALOG_IMPORTED_AT, 0L)

    fun setCatalogImportedAt(context: Context, at: Long) {
        prefs(context).edit().putLong(KEY_CATALOG_IMPORTED_AT, at).apply()
    }

    /** "salt:hash" of the admin-PIN recovery code (see RecoveryCode), or null if none was made. */
    fun recoveryCodeHash(context: Context): String? =
        prefs(context).getString(KEY_RECOVERY_CODE_HASH, null)?.takeIf { it.isNotBlank() }

    fun setRecoveryCodeHash(context: Context, value: String?) {
        prefs(context).edit().apply {
            if (value == null) remove(KEY_RECOVERY_CODE_HASH) else putString(KEY_RECOVERY_CODE_HASH, value)
        }.apply()
    }

    /**
     * Calls [listener] on the main thread whenever any setting changes,
     * including a restore. SharedPreferences only holds listeners weakly, so
     * the caller must keep its own reference until [unregisterChangeListener].
     */
    fun registerChangeListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterChangeListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }

    /** Persisted currency symbol, so it survives app restarts instead of resetting to "$" every time. */
    fun currencySymbol(context: Context): String =
        prefs(context).getString(KEY_CURRENCY_SYMBOL, "৳") ?: "৳"

    fun setCurrencySymbol(context: Context, value: String) {
        prefs(context).edit().putString(KEY_CURRENCY_SYMBOL, value.ifBlank { "৳" }).apply()
    }

    fun businessName(context: Context): String =
        prefs(context).getString(KEY_BUSINESS_NAME, "") ?: ""

    fun setBusinessName(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BUSINESS_NAME, value).apply()
    }

    fun businessAddress(context: Context): String =
        prefs(context).getString(KEY_BUSINESS_ADDRESS, "") ?: ""

    fun setBusinessAddress(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BUSINESS_ADDRESS, value).apply()
    }

    fun businessPhone(context: Context): String =
        prefs(context).getString(KEY_BUSINESS_PHONE, "") ?: ""

    fun setBusinessPhone(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BUSINESS_PHONE, value).apply()
    }

    private const val SEP = "\u0001"

    /** The editable list of bank names shown as quick-pick chips at checkout. */
    fun bankNames(context: Context): List<String> {
        val saved = list(context, KEY_BANK_NAMES) ?: defaultBankNames
        // A list saved before mobile services had their own still holds bKash and Nagad.
        return if (prefs(context).contains(KEY_MOBILE_NAMES)) saved
        else saved.filterNot { PaymentOptions.isMobileWallet(it) }
    }

    fun setBankNames(context: Context, names: List<String>) {
        // From here the bank list is exactly what is saved.
        if (!prefs(context).contains(KEY_MOBILE_NAMES)) setMobileNames(context, PaymentOptions.defaultMobileNames)
        setList(context, KEY_BANK_NAMES, names)
    }

    /** The mobile payment services (bKash, Nagad, …) offered under "Mobile payment". */
    fun mobileNames(context: Context): List<String> =
        list(context, KEY_MOBILE_NAMES) ?: PaymentOptions.defaultMobileNames

    fun setMobileNames(context: Context, names: List<String>) = setList(context, KEY_MOBILE_NAMES, names)

    /** Payment methods the owner added. */
    fun customMethods(context: Context): List<String> = list(context, KEY_CUSTOM_METHODS).orEmpty()

    fun setCustomMethods(context: Context, names: List<String>) = setList(context, KEY_CUSTOM_METHODS, names)

    /** Built-in payment methods the owner switched off. */
    fun hiddenMethods(context: Context): List<String> = list(context, KEY_HIDDEN_METHODS).orEmpty()

    fun setHiddenMethods(context: Context, names: List<String>) = setList(context, KEY_HIDDEN_METHODS, names)

    /** The methods offered when money is taken or given. */
    fun paymentMethods(context: Context): List<String> =
        PaymentOptions.methods(hiddenMethods(context), customMethods(context))

    private fun list(context: Context, key: String): List<String>? =
        prefs(context).getString(key, null)?.split(SEP)?.filter { it.isNotBlank() }

    private fun setList(context: Context, key: String, names: List<String>) {
        val cleaned = names.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        prefs(context).edit().putString(key, cleaned.joinToString(SEP)).apply()
    }

    /** The owner's payment charges, as [PaymentCharge] writes them. */
    fun paymentRates(context: Context): String? = prefs(context).getString(KEY_PAYMENT_RATES, null)

    fun setPaymentRates(context: Context, json: String) {
        prefs(context).edit().putString(KEY_PAYMENT_RATES, json).apply()
    }

    /** Extra-charge names the owner typed, offered again in the cart after the built-in ones. */
    fun chargeNames(context: Context): List<String> =
        prefs(context).getString(KEY_CHARGE_NAMES, null)?.split(SEP)?.filter { it.isNotBlank() }.orEmpty()

    fun setChargeNames(context: Context, names: List<String>) {
        prefs(context).edit().putString(KEY_CHARGE_NAMES, names.joinToString(SEP)).apply()
    }

    /** Thermal printer paper width in mm — 58 (narrow, most common) or 80 (wide). Affects how many characters fit per line. */
    fun paperWidthMm(context: Context): Int =
        prefs(context).getInt(KEY_PAPER_WIDTH_MM, 58)

    fun setPaperWidthMm(context: Context, mm: Int) {
        prefs(context).edit().putInt(KEY_PAPER_WIDTH_MM, mm).apply()
    }

    fun themeMode(context: Context): ThemeMode =
        runCatching { ThemeMode.valueOf(prefs(context).getString(KEY_THEME_MODE, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM)

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun accentPreset(context: Context): AccentPreset =
        runCatching { AccentPreset.valueOf(prefs(context).getString(KEY_ACCENT_PRESET, null) ?: "") }
            .getOrDefault(AccentPreset.BLUE)

    fun setAccentPreset(context: Context, preset: AccentPreset) {
        prefs(context).edit().putString(KEY_ACCENT_PRESET, preset.name).apply()
    }

    fun setPureBlack(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_PURE_BLACK, on).apply()
    }

    fun setHighContrast(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIGH_CONTRAST, on).apply()
    }

    fun setTextSize(context: Context, size: TextSize) {
        prefs(context).edit().putString(KEY_TEXT_SIZE, size.name).apply()
    }

    fun setCornerStyle(context: Context, style: CornerStyle) {
        prefs(context).edit().putString(KEY_CORNER_STYLE, style.name).apply()
    }

    fun setNicknameSize(context: Context, size: NicknameSize) {
        prefs(context).edit().putString(KEY_NICKNAME_SIZE, size.name).apply()
    }

    /** Puts every saved look setting into [ThemeState]: at launch and after a restore. */
    fun loadTheme(context: Context) {
        val saved = prefs(context)
        ThemeState.mode = themeMode(context)
        ThemeState.preset = accentPreset(context)
        ThemeState.pureBlack = saved.getBoolean(KEY_PURE_BLACK, false)
        ThemeState.highContrast = saved.getBoolean(KEY_HIGH_CONTRAST, false)
        ThemeState.textSize = TextSize.entries.firstOrNull { it.name == saved.getString(KEY_TEXT_SIZE, null) }
            ?: TextSize.NORMAL
        ThemeState.corners = CornerStyle.entries.firstOrNull { it.name == saved.getString(KEY_CORNER_STYLE, null) }
            ?: CornerStyle.ROUNDED
        ThemeState.nicknameSize = NicknameSize.entries.firstOrNull { it.name == saved.getString(KEY_NICKNAME_SIZE, null) }
            ?: NicknameSize.MEDIUM
    }

    /** Path to a logo image copied into internal storage (see ImageStore.BUSINESS_LOGO_DIR), or null if none set. */
    fun businessLogoPath(context: Context): String? =
        prefs(context).getString(KEY_BUSINESS_LOGO_PATH, null)

    fun setBusinessLogoPath(context: Context, path: String?) {
        prefs(context).edit().putString(KEY_BUSINESS_LOGO_PATH, path).apply()
    }

    /** The closing line on every bill: the owner's own (which may be empty), or "Thank you!" in the bill language. */
    fun footerMessage(context: Context): String =
        prefs(context).getString(KEY_FOOTER_MESSAGE, null)
            ?.takeUnless { it == OLD_DEFAULT_FOOTER }
            ?: docStr(R.string.doc_thank_you)

    fun setFooterMessage(context: Context, value: String) {
        prefs(context).edit().apply {
            putString(KEY_FOOTER_MESSAGE, value)
        }.apply()
    }

    // --- Bill field visibility toggles — all default to true (show everything), so existing bills look unchanged until a user turns something off. ---

    fun showStaffNameOnBill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_STAFF_NAME, true)
    fun setShowStaffNameOnBill(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_SHOW_STAFF_NAME, value).apply() }

    fun showAmountInWordsOnBill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_AMOUNT_IN_WORDS, true)
    fun setShowAmountInWordsOnBill(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_SHOW_AMOUNT_IN_WORDS, value).apply() }

    /** Whether the Sell screen asks how much of a product sold by weight or length. */
    fun askQuantity(context: Context): Boolean = prefs(context).getBoolean(KEY_ASK_QUANTITY, true)
    fun setAskQuantity(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_ASK_QUANTITY, value).apply() }

    fun showItemNotesOnBill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_ITEM_NOTES, true)
    fun setShowItemNotesOnBill(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_SHOW_ITEM_NOTES, value).apply() }

    fun showCustomerNameOnBill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_CUSTOMER_NAME, true)
    fun setShowCustomerNameOnBill(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_SHOW_CUSTOMER_NAME, value).apply() }

    fun showBusinessAddressOnBill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_BUSINESS_ADDRESS, true)
    fun setShowBusinessAddressOnBill(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_SHOW_BUSINESS_ADDRESS, value).apply() }

    fun showBusinessPhoneOnBill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_BUSINESS_PHONE, true)
    fun setShowBusinessPhoneOnBill(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_SHOW_BUSINESS_PHONE, value).apply() }

    /** "SMALL", "MEDIUM" (default) or "LARGE" — scales text on every bill renderer. */
    fun billFontSize(context: Context): String = prefs(context).getString(KEY_BILL_FONT_SIZE, "MEDIUM") ?: "MEDIUM"
    fun setBillFontSize(context: Context, size: String) { prefs(context).edit().putString(KEY_BILL_FONT_SIZE, size).apply() }

    /** Order of the reorderable header fields — see [defaultBillFieldOrder]. */
    fun billFieldOrder(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_BILL_FIELD_ORDER, null) ?: return defaultBillFieldOrder
        val saved = raw.split(SEP).filter { it.isNotBlank() }
        // Guard against a stale/corrupt list missing a key (e.g. after an app update).
        return if (saved.toSet() == defaultBillFieldOrder.toSet()) saved else defaultBillFieldOrder
    }

    fun setBillFieldOrder(context: Context, order: List<String>) {
        prefs(context).edit().putString(KEY_BILL_FIELD_ORDER, order.joinToString(SEP)).apply()
    }

    /** The bill designer's saved layout as JSON (see TemplateStore), or null for the default. */
    fun receiptTemplate(context: Context): String? = prefs(context).getString(KEY_RECEIPT_TEMPLATE, null)

    fun setReceiptTemplate(context: Context, json: String?) {
        prefs(context).edit().putString(KEY_RECEIPT_TEMPLATE, json).apply()
    }

    /**
     * The saved design of another paper (a money receipt or the quotation) as JSON, under [key], or
     * null for its default. Stored beside the bill design, so a backup carries it.
     */
    fun docTemplate(context: Context, key: String): String? = prefs(context).getString(key, null)

    fun setDocTemplate(context: Context, key: String, json: String?) {
        prefs(context).edit().putString(key, json).apply()
    }

    /** The owner's named bill designs as JSON (see DesignLibrary), or null for none. Backed up with the settings. */
    fun savedDesigns(context: Context): String? = prefs(context).getString(KEY_SAVED_DESIGNS, null)

    fun setSavedDesigns(context: Context, json: String?) {
        prefs(context).edit().putString(KEY_SAVED_DESIGNS, json).apply()
    }

    // --- Backup / restore (BackupManager) ---
    // Works on every stored key rather than a fixed list, so a setting added
    // later is backed up and restored without anyone remembering to add it here.

    /** Every setting currently stored. Keys never set are absent (they use their defaults). */
    fun allValues(context: Context): Map<String, *> = prefs(context).all

    /**
     * Replaces every stored setting with [values], so the app ends up set up
     * exactly as it was when the backup was made. A key absent from [values]
     * goes back to its default. Supported value types: String, Boolean, Int,
     * Long, Float and Set<String> — the types SharedPreferences itself stores.
     */
    fun replaceAll(context: Context, values: Map<String, Any>) {
        val editor = prefs(context).edit().clear()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        // commit(), not apply(): the restore reads these back straight away.
        editor.commit()
    }
}
