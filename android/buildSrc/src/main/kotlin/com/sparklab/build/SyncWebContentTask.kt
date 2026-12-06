package com.sparklab.build

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

/**
 * Copies the web app's authored content into a generated assets directory.
 *
 * The web app (`../app`) is the single source of truth for content. Android
 * never keeps its own copy in `src/`; this task runs on every build and AGP
 * merges the output as a generated asset source:
 *
 *   assets/data/ (all JSON)        ← app/public/data/
 *   assets/elements/manifest.json  ← app/public/elements/manifest.json
 *   assets/elements/png_512/ (PNG) ← app/public/elements/png_512/
 *   assets/locales/(tag)/translation.json ← app/public/locales/
 */
@CacheableTask
abstract class SyncWebContentTask : DefaultTask() {

    /** `app/public/data` in the web app. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dataDir: DirectoryProperty

    /** `app/public/elements` in the web app. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val elementsDir: DirectoryProperty

    /** `app/public/locales`: shipped so ContentLocalizer can read the `content.*` translations. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val localesDir: DirectoryProperty

    /** Only these locale folders are shipped (gradle.properties `sparklab.shippedLocales`). */
    @get:Input
    abstract val shippedLocales: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun sync() {
        val out = outputDir.get().asFile
        fs.sync {
            into(out)
            from(dataDir) {
                include("*.json")
                into("data")
            }
            from(elementsDir) {
                include("manifest.json", "png_512/*.png")
                into("elements")
            }
            from(localesDir) {
                shippedLocales.get().forEach { include("$it/translation.json") }
                into("locales")
            }
        }
        val jsonCount = out.resolve("data").listFiles { f -> f.extension == "json" }?.size ?: 0
        if (jsonCount == 0) {
            error("No content JSON found in ${dataDir.get().asFile}. Is sparklab.webAppDir correct?")
        }
    }
}
