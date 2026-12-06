package com.sparklab.content

import android.content.res.AssetManager
import android.util.Log
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.content.ContentParser
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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

    fun cachedOrNull(): ContentBundle? = cached

    /** Throws [com.sparklab.engine.content.ContentValidationException] on invalid content. */
    suspend fun load(): ContentBundle {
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
