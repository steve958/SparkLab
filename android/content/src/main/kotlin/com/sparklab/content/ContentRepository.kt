package com.sparklab.content

import android.content.res.AssetManager
import android.util.Log
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.content.ContentParser
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Loads and validates the bundled content once, then caches it.
 * Android equivalent of `loadContent()` in the web's src/data/loader.ts.
 * The JSON is synced from app/public/data at build time (see build.gradle.kts).
 */
class ContentRepository(
    private val assets: AssetManager,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    @Volatile
    private var cached: ContentBundle? = null

    /**
     * The language on screen, set by the activity before anything loads
     * content. (The application context doesn't follow per-app languages
     * below Android 13, so it can't be read from there.)
     */
    private val locale = MutableStateFlow<Locale?>(null)

    fun setLocale(value: Locale) {
        locale.value = value
    }

    /** The content in the current language; emits again when the language changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val localized: Flow<ContentBundle> = locale.filterNotNull().distinctUntilChanged().mapLatest { localizer(it).localize(loadEnglish()) }

    suspend fun load(): ContentBundle = localized.first()

    /** Translations for the current language. */
    suspend fun localizer(): ContentLocalizer = localizer(locale.filterNotNull().first())

    /** Throws [com.sparklab.engine.content.ContentValidationException] on invalid content. */
    private suspend fun loadEnglish(): ContentBundle {
        cached?.let { return it }
        return mutex.withLock {
            cached ?: withContext(io) {
                ContentParser.parse(
                    readFile = { name -> assets.open("$DATA_DIR/$name").bufferedReader().use { it.readText() } },
                    onWarning = { Log.w(TAG, it) },
                )
            }.also { cached = it }
        }
    }

    fun clearCache() {
        cached = null
        localizers.clear()
    }

    private val localizers = java.util.concurrent.ConcurrentHashMap<String, ContentLocalizer>()

    /**
     * Translations of authored content for [locale] (see [ContentLocalizer]).
     * Tries `lang-Script` then `lang`; plain `sr` maps to `sr-Latn`, the only
     * Serbian the web ships. English and unknown locales get
     * [ContentLocalizer.NONE], which falls back to the content JSON.
     */
    suspend fun localizer(locale: Locale): ContentLocalizer {
        val lang = locale.language
        val candidates = buildList {
            if (locale.script.isNotEmpty()) add("$lang-${locale.script}")
            if (lang == "sr") add("sr-Latn")
            add(lang)
        }.distinct()
        val tag = candidates.firstOrNull { it in availableLocales() } ?: return ContentLocalizer.NONE
        if (tag == BASE_LOCALE) return ContentLocalizer.NONE
        localizers[tag]?.let { return it }
        return withContext(io) {
            val text = assets.open("$LOCALES_DIR/$tag/translation.json").bufferedReader().use { it.readText() }
            ContentLocalizer.fromTranslationJson(text)
        }.also { localizers[tag] = it }
    }

    private fun availableLocales(): Set<String> = assets.list(LOCALES_DIR)?.toSet().orEmpty()

    private companion object {
        const val DATA_DIR = "data"
        const val TAG = "SparkLabContent"
        const val LOCALES_DIR = "locales"
        const val BASE_LOCALE = "en"
    }
}
