package licenses

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** Something Chunkyard is built on. */
internal class Entry(val name: String, val version: String, val licenses: List<String>, val texts: List<String>) {

    companion object {

        fun toJson(entries: List<Entry>): String = JsonOutput.toJson(
            entries.map { mapOf("name" to it.name, "version" to it.version, "licenses" to it.licenses, "texts" to it.texts) },
        )
    }
}

/** Writes licenses.txt, which goes with every copy of Chunkyard and which the web app links to. */
@CacheableTask
abstract class LicenseFile : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val intro: RegularFileProperty

    /** Replaces ${...} in the intro. */
    @get:Input
    abstract val values: MapProperty<String, String>

    /** What [LibraryList] found. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val libraries: RegularFileProperty

    /** What Vite put into the web app. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val webPackages: RegularFileProperty

    /** The libraries were already checked against it, the web packages are checked here. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val allowed: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val ownLicense: RegularFileProperty

    @get:OutputDirectory
    abstract val folder: DirectoryProperty

    @TaskAction
    fun write() {
        val entries = readLibraries() + readWebPackages()
        // Hundreds of libraries share the same few texts, so each text is there once.
        val owners = linkedMapOf<String, MutableList<String>>()
        entries.forEach { entry ->
            entry.texts.map(::tidy).distinct().forEach { owners.getOrPut(it) { mutableListOf() } += entry.name }
        }
        val sections = listOf(
            values.get().entries.fold(read(intro)) { text, (name, value) -> text.replace("\${$name}", value) },
            entries.joinToString("\n") { "${it.name} ${it.version}: ${it.licenses.joinToString(" or ")}" },
        ) + owners.map { (text, names) -> "${names.joinToString("\n")}\n\n$text" } + "Chunkyard\n\n${read(ownLicense)}"

        folder.file("licenses.txt").get().asFile.writeText(sections.joinToString("\n\n$LINE\n\n") { it.trim('\n') } + "\n")
    }

    private fun readLibraries() = json(libraries.get().asFile).map {
        Entry(it["name"] as String, it["version"] as String, strings(it["licenses"]), strings(it["texts"]))
    }

    private fun readWebPackages(): List<Entry> {
        @Suppress("UNCHECKED_CAST")
        val rules = (JsonSlurper().parse(allowed.get().asFile) as Map<String, List<Map<String, String>>>)
        val names = rules.getValue("allowedLicenses").map { it["moduleLicense"] }
        return json(webPackages.get().asFile).map {
            val name = it["name"] as String
            val license = it["identifier"] as String?
            val text = it["text"] as String?
            if (license !in names || text == null) {
                throw GradleException("$name has the license $license, which is not in ${allowed.get()}, or no license text.")
            }
            Entry(name, it["version"] as String, listOf(license!!), listOf(text))
        }
    }

    private fun read(file: RegularFileProperty) = file.get().asFile.readText()

    private fun tidy(text: String) = text.replace("\r\n", "\n").lines().joinToString("\n") { it.trimEnd() }.trim('\n')

    @Suppress("UNCHECKED_CAST")
    private fun json(file: File) = JsonSlurper().parse(file) as List<Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun strings(value: Any?) = value as List<String>

    private companion object {
        val LINE = "-".repeat(80)
    }
}
