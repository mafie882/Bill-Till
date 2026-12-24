package com.billtill.app.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import com.billtill.app.R
import com.billtill.app.data.SettingsPrefs
import java.util.Locale

/** The language of the app's own screens. [tag] is what's stored. */
enum class AppLanguage(val tag: String) { PHONE(""), ENGLISH("en"), BANGLA("bn") }

/** The language customers see on bills and receipts. */
enum class BillLanguage(val tag: String) { SAME_AS_APP(""), ENGLISH("en"), BANGLA("bn") }

/**
 * The two chosen languages. All text lives in res/values/strings.xml
 * (English) and res/values-bn/strings.xml (Bangla); read it with [str] for
 * the screens and [docStr] for anything a customer is handed. Both work
 * anywhere, not only inside a Composable.
 *
 * The phone's default [Locale] is deliberately left alone: changing it would
 * make number formatting elsewhere produce Bangla digits, which the amount
 * fields can't read back. Digits stay 0-9 in both languages.
 */
object Lang {
    private lateinit var app: Context
    private lateinit var screen: Resources
    private lateinit var bill: Resources

    fun init(context: Context) {
        app = context.applicationContext
        refresh()
    }

    /** Re-reads both settings: call after changing or restoring them. */
    fun refresh() {
        screen = resourcesFor(SettingsPrefs.appLanguage(app).tag)
        val billTag = SettingsPrefs.billLanguage(app).tag
        bill = if (billTag.isEmpty()) screen else resourcesFor(billTag)
    }

    /**
     * What an Activity applies so Android's own widgets (date pickers) use the
     * chosen language too; null when following the phone.
     */
    fun activityOverride(): Configuration? =
        SettingsPrefs.appLanguage(app).tag.takeIf { it.isNotEmpty() }?.let(::override)

    /** "en" or "bn": the language the screens are actually showing. */
    val screenLanguage: String get() = screen.getString(R.string.lang_code)

    val isBanglaBill: Boolean get() = bill.getString(R.string.lang_code) == "bn"

    val screenLocale: Locale get() = localeFor(screenLanguage)
    val billLocale: Locale get() = localeFor(bill.getString(R.string.lang_code))

    internal fun screenText(@StringRes id: Int, args: Array<out Any?>): String = text(screen, id, args)
    internal fun billText(@StringRes id: Int, args: Array<out Any?>): String = text(bill, id, args)

    // Formatted with Locale.US so that numbers passed in keep 0-9.
    private fun text(resources: Resources, id: Int, args: Array<out Any?>): String =
        if (args.isEmpty()) resources.getString(id)
        else String.format(Locale.US, resources.getString(id), *args)

    private fun resourcesFor(tag: String): Resources =
        if (tag.isEmpty()) app.resources else app.createConfigurationContext(override(tag)).resources

    private fun override(tag: String): Configuration = Configuration().apply {
        fontScale = 0f // "not set", so the phone's text size is kept
        setLocale(Locale.forLanguageTag(tag))
    }

    /** The phone's own locale (with its date habits) when it speaks [language] already. */
    private fun localeFor(language: String): Locale {
        val phone = Locale.getDefault()
        return if (phone.language == language) phone else Locale(language)
    }
}

/** Text for the app's screens. */
fun str(@StringRes id: Int, vararg args: Any?): String = Lang.screenText(id, args)

/** Text for bills and receipts, in the bill language. */
fun docStr(@StringRes id: Int, vararg args: Any?): String = Lang.billText(id, args)
