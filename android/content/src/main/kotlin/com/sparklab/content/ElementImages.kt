package com.sparklab.content

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Element card artwork (118 × 512px PNGs). Port of src/data/element-images.ts:
 * look up by symbol via the pack's manifest, because the pack's names can be
 * spelled differently from elements.json (Aluminium/Aluminum).
 */
class ElementImages(private val assets: AssetManager) {

    @Serializable
    private data class Entry(
        @SerialName("atomic_number") val atomicNumber: Int,
        val symbol: String,
        val name: String,
        @SerialName("png_512") val png512: String,
    )

    private val bySymbol: Map<String, Entry> by lazy {
        val text = assets.open("elements/manifest.json").bufferedReader().use { it.readText() }
        json.decodeFromString<List<Entry>>(text).associateBy { it.symbol }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }

    /** Asset path such as `elements/png_512/001_H_Hydrogen.png`, or null. */
    fun assetPath(symbol: String): String? = bySymbol[symbol]?.let { "elements/${it.png512}" }

    /** Decodes the card, downsampled by [inSampleSize] (2 → 256px). Call off the main thread. */
    fun loadBitmap(symbol: String, inSampleSize: Int = 1): Bitmap? {
        val path = assetPath(symbol) ?: return null
        val options = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
    }
}
