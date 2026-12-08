package dev.spiegl.flyingcarpet

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/**
 * The app's language, chosen in the UI page's first section, “App language” (black-yellow theme,
 * “App language — the first section and the first chip”).
 *
 * The choice is applied through AppCompat's per-app locales and **also kept in the UI page's own
 * preferences** ([KEY], a BCP-47 tag, empty for “System default”), so it travels in the export,
 * and is asserted again when the app starts: EMUI does not keep the system's per-app locale across
 * a sideload update, and below Android 13 AppCompat keeps it only through its own store.
 *
 * The app is translated into Japanese and English and nothing else, so the picker offers those
 * two and “System default”. The list is read from `res/xml/locales_config.xml`, the same file the
 * manifest declares, so the picker and the system's own per-app language screen cannot drift
 * apart.
 */
object AppLanguage {
    const val KEY = "app_language"

    /** Always on top of the picker, outside the box that scrolls, in this order. */
    const val PINNED_JAPANESE = "ja"
    const val PINNED_ENGLISH = "en-US"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(Settings.PREFS, Context.MODE_PRIVATE)

    /** The stored tag; empty means the system's language. */
    fun tag(context: Context): String = prefs(context).getString(KEY, "").orEmpty()

    fun set(context: Context, tag: String) {
        prefs(context).edit().putString(KEY, tag).apply()
        apply(tag)
    }

    /** At start: put the stored choice back, before any activity is made. */
    fun reassert(context: Context) {
        val tag = tag(context)
        if (tag.isEmpty()) return
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != tag) apply(tag)
    }

    private fun apply(tag: String) {
        AppCompatDelegate.setApplicationLocales(
            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
        )
    }

    /**
     * A context whose strings are in the chosen language. Below Android 13 the choice reaches
     * activity contexts only, so every string built off the application context or a service —
     * a notification, a toast from a background job — is resolved through this.
     */
    fun localized(context: Context): Context {
        val tag = tag(context)
        if (tag.isEmpty()) return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(configuration)
    }

    /** The languages the app declares, in the order of `locales_config.xml`. */
    fun listedTags(context: Context): List<String> {
        val tags = mutableListOf<String>()
        runCatching {
            val parser = context.resources.getXml(R.xml.locales_config)
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                    parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name")?.let(tags::add)
                }
            }
            parser.close()
        }
        return (listOf(PINNED_JAPANESE, PINNED_ENGLISH) + tags).distinct()
    }

    /**
     * What the picker shows of one language: its name in its own language, its country beneath,
     * the tag of that country and its flag. A tag without a country (“ja”) shows its main
     * country (Japan, `ja-JP`); what is stored and applied stays the declared tag.
     */
    class Entry(val tag: String) {
        val locale: Locale = Locale.forLanguageTag(tag)

        val country: String = locale.country.ifEmpty { MAIN_COUNTRY[locale.language].orEmpty() }

        val name: String
            get() = locale.getDisplayLanguage(locale)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }

        val countryName: String
            get() = if (country.isEmpty()) "" else Locale("", country).getDisplayCountry(locale)

        val shownTag: String
            get() = if (country.isEmpty()) locale.language else "${locale.language}-$country"

        val flag: Int
            get() = FLAGS[country] ?: R.drawable.sk_flag_globe
    }

    private val MAIN_COUNTRY = mapOf("ja" to "JP", "en" to "US")

    private val FLAGS = mapOf(
        "JP" to R.drawable.sk_flag_jp,
        "US" to R.drawable.sk_flag_us,
    )

    /** A language written in its own language, with its tag: “日本語 (ja-JP)”. */
    fun displayName(tag: String): String {
        val entry = Entry(tag)
        return "${entry.name} (${entry.shownTag})"
    }
}
