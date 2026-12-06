package com.sparklab.build

import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Converts the web app's i18next files (`public/locales/<tag>/translation.json`)
 * into Android resources, so translators keep editing one file per locale.
 *
 * Output (an AGP generated res directory):
 *   values/strings.xml               ← en (the base locale)
 *   values-de/strings.xml, ...       ← other locales
 *   values-b+sr+Latn/strings.xml     ← BCP-47 tags with a script/region
 *   xml/locales_config.xml           ← per-app language list (android:localeConfig)
 *   values/shipped_locales.xml       ← the same list as a string array, for the Settings picker
 *
 * Only the locales in [GenerateAndroidStringsTask.shippedLocales] are
 * generated (gradle.properties `sparklab.shippedLocales`); the web keeps
 * every locale folder.
 *
 * Mapping rules:
 *   - Nested keys are flattened and dots become underscores:
 *     `game.add_atom_aria` → `R.string.game_add_atom_aria`.
 *   - `{{name}}` placeholders become positional `%1$s`, `%2$s`, ... The position
 *     of each name comes from the base-locale string, so every locale passes
 *     arguments in the same order.
 *   - i18next plural suffixes (`_zero/_one/_two/_few/_many/_other`) become a
 *     `<plurals>` resource named after the key without the suffix.
 *   - Keys that exist only in a translation (not in the base locale) are
 *     skipped with a warning; missing translations fall back to the base.
 */
@CacheableTask
abstract class GenerateAndroidStringsTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val localesDir: DirectoryProperty

    @get:Input
    abstract val baseLocale: Property<String>

    /** i18next tags to ship, e.g. `en`, `sr-Latn`. Must include [baseLocale]. */
    @get:Input
    abstract val shippedLocales: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val root = localesDir.get().asFile
        val out = outputDir.get().asFile
        out.deleteRecursively()

        val base = baseLocale.get()
        val available = root.listFiles { f -> f.isDirectory && File(f, "translation.json").isFile }
            ?.map { it.name }?.sorted()
            ?: emptyList()
        val shipped = shippedLocales.get()
        require(base in shipped) { "Base locale '$base' must be in sparklab.shippedLocales $shipped" }
        val missing = shipped - available.toSet()
        require(missing.isEmpty()) { "sparklab.shippedLocales lists $missing, but $root has no such translation.json" }
        val locales = available.filter { it in shipped }

        val baseFile = I18nextToAndroid.parse(File(root, "$base/translation.json"))
        val placeholderOrder = I18nextToAndroid.placeholderOrder(baseFile)

        for (tag in locales) {
            val strings = if (tag == base) baseFile else I18nextToAndroid.parse(File(root, "$tag/translation.json"))
            val result = I18nextToAndroid.toXml(strings, baseFile, placeholderOrder)
            result.warnings.forEach { logger.warn("[$tag] $it") }
            val dir = File(out, I18nextToAndroid.valuesDirName(tag, base))
            dir.mkdirs()
            File(dir, "strings.xml").writeText(result.xml)
        }

        File(out, "xml").mkdirs()
        File(out, "xml/locales_config.xml").writeText(I18nextToAndroid.localesConfig(locales, base))
        File(out, "values/shipped_locales.xml").writeText(I18nextToAndroid.shippedLocalesArray(locales, base))
    }
}

/** Pure conversion logic, kept separate from the task so it is easy to unit test. */
object I18nextToAndroid {

    private val PLURAL_SUFFIX = Regex("^(.*)_(zero|one|two|few|many|other)$")
    private val PLACEHOLDER = Regex("\\{\\{\\s*([A-Za-z0-9_]+)(?:\\s*,[^}]*)?\\s*}}")

    /**
     * Top-level sections that are NOT UI strings. `content` holds translated
     * authored content (mission titles, world names, mastery questions) that
     * is looked up dynamically by id; it ships as an asset and is read by
     * ContentLocalizer instead.
     */
    val EXCLUDED_SECTIONS = setOf("content")

    /** A flattened translation file: dotted key → text, in file order. */
    fun parse(file: File): LinkedHashMap<String, String> {
        val json = JsonSlurper().parse(file, "UTF-8") as Map<*, *>
        val out = LinkedHashMap<String, String>()
        json.forEach { (k, v) -> if (k !in EXCLUDED_SECTIONS) flatten(v, "$k", out) }
        return out
    }

    private fun flatten(node: Any?, prefix: String, out: MutableMap<String, String>) {
        when (node) {
            is Map<*, *> -> node.forEach { (k, v) -> flatten(v, if (prefix.isEmpty()) "$k" else "$prefix.$k", out) }
            null -> Unit
            else -> out[prefix] = node.toString()
        }
    }

    /** Base resource name → ordered placeholder names, taken from the base locale. */
    fun placeholderOrder(base: Map<String, String>): Map<String, List<String>> {
        val order = LinkedHashMap<String, MutableList<String>>()
        // Read plural "other" forms first; they usually contain every placeholder.
        val keys = base.keys.sortedBy { if (it.endsWith("_other")) 0 else 1 }
        for (key in keys) {
            val name = resourceName(groupKey(key, base.keys))
            val list = order.getOrPut(name) { mutableListOf() }
            PLACEHOLDER.findAll(base.getValue(key)).forEach { m ->
                val p = m.groupValues[1]
                if (p !in list) list += p
            }
        }
        return order
    }

    class Result(val xml: String, val warnings: List<String>)

    fun toXml(
        strings: Map<String, String>,
        base: Map<String, String>,
        placeholderOrder: Map<String, List<String>>,
    ): Result {
        val warnings = mutableListOf<String>()
        val singles = LinkedHashMap<String, String>()
        val plurals = LinkedHashMap<String, LinkedHashMap<String, String>>()
        val seenFrom = HashMap<String, String>()

        for ((key, text) in strings) {
            if (key !in base) {
                warnings += "Key '$key' is not in the base locale; skipped."
                continue
            }
            val group = groupKey(key, base.keys)
            val name = resourceName(group)
            val previous = seenFrom.putIfAbsent(name, group)
            if (previous != null && previous != group) {
                error("Resource name collision: '$previous' and '$group' both map to '$name'")
            }
            if (group != key) {
                val quantity = PLURAL_SUFFIX.matchEntire(key)!!.groupValues[2]
                plurals.getOrPut(name) { LinkedHashMap() }[quantity] = text
            } else {
                singles[name] = text
            }
        }

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        sb.append("<!-- GENERATED from the web app's public/locales by GenerateAndroidStringsTask. Do not edit. -->\n")
        sb.append("<resources>\n")
        for ((name, text) in singles) {
            val (value, hasArgs) = convert(text, placeholderOrder[name].orEmpty(), name, warnings)
            val formatted = if (!hasArgs && text.contains('%')) " formatted=\"false\"" else ""
            sb.append("    <string name=\"").append(name).append('"').append(formatted).append('>')
                .append(value).append("</string>\n")
        }
        for ((name, forms) in plurals) {
            sb.append("    <plurals name=\"").append(name).append("\">\n")
            for ((quantity, text) in forms) {
                val (value, _) = convert(text, placeholderOrder[name].orEmpty(), name, warnings)
                sb.append("        <item quantity=\"").append(quantity).append("\">").append(value).append("</item>\n")
            }
            sb.append("    </plurals>\n")
        }
        sb.append("</resources>\n")
        return Result(sb.toString(), warnings)
    }

    /** Returns the escaped Android value and whether it contains format arguments. */
    private fun convert(
        text: String,
        order: List<String>,
        name: String,
        warnings: MutableList<String>,
    ): Pair<String, Boolean> {
        val matches = PLACEHOLDER.findAll(text).toList()
        val hasArgs = matches.isNotEmpty()
        val sb = StringBuilder()
        var last = 0
        for (m in matches) {
            sb.append(escape(text.substring(last, m.range.first), hasArgs))
            val p = m.groupValues[1]
            val index = order.indexOf(p)
            if (index < 0) {
                warnings += "Placeholder '{{$p}}' in '$name' is not in the base locale; left as text."
                sb.append(escape(m.value, hasArgs))
            } else {
                sb.append('%').append(index + 1).append("\$s")
            }
            last = m.range.last + 1
        }
        sb.append(escape(text.substring(last), hasArgs))
        var value = sb.toString()
        // A leading @ or ? would be read as a resource reference.
        if (value.startsWith("@") || value.startsWith("?")) value = "\\$value"
        // aapt collapses/trims unquoted whitespace; quote to preserve it.
        if (text.isNotEmpty() && (text.first().isWhitespace() || text.last().isWhitespace() || "  " in text)) {
            value = "\"$value\""
        }
        return value to hasArgs
    }

    private fun escape(s: String, hasArgs: Boolean): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '%' -> sb.append(if (hasArgs) "%%" else "%")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** `foo.bar_one` → `foo.bar` when the base locale has `foo.bar_other`; otherwise unchanged. */
    private fun groupKey(key: String, baseKeys: Set<String>): String {
        val m = PLURAL_SUFFIX.matchEntire(key) ?: return key
        val stem = m.groupValues[1]
        return if ("${stem}_other" in baseKeys) stem else key
    }

    fun resourceName(key: String): String {
        val name = key.replace(Regex("[^A-Za-z0-9_]"), "_")
        return if (name.first().isLetter()) name else "s_$name"
    }

    /** `en` (base) → `values`, `de` → `values-de`, `sr-Latn` → `values-b+sr+Latn`. */
    fun valuesDirName(tag: String, base: String): String = when {
        tag == base -> "values"
        tag.contains('-') -> "values-b+" + tag.replace('-', '+')
        else -> "values-$tag"
    }

    /** The shipped i18next tags (base first) as a non-translatable string array. */
    fun shippedLocalesArray(locales: List<String>, base: String): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<!-- GENERATED by GenerateAndroidStringsTask from sparklab.shippedLocales. Do not edit. -->\n")
        append("<resources>\n    <string-array name=\"shipped_locales\" translatable=\"false\">\n")
        (listOf(base) + locales.filter { it != base }).forEach { append("        <item>").append(it).append("</item>\n") }
        append("    </string-array>\n</resources>\n")
    }

    fun localesConfig(locales: List<String>, base: String): String {
        val ordered = listOf(base) + locales.filter { it != base }
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            append("<!-- GENERATED by GenerateAndroidStringsTask. Do not edit. -->\n")
            append("<locale-config xmlns:android=\"http://schemas.android.com/apk/res/android\">\n")
            ordered.forEach { append("    <locale android:name=\"").append(it).append("\" />\n") }
            append("</locale-config>\n")
        }
    }
}
