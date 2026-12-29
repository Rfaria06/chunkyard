package licenses

import com.github.jk1.license.LicenseReportExtension
import com.github.jk1.license.ModuleData
import com.github.jk1.license.ProjectData
import com.github.jk1.license.render.ReportRenderer
import org.gradle.api.GradleException
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import java.io.File

/** Libraries under these licenses may be passed on without a text of their own. */
private val NEEDS_NO_OWN_TEXT = Regex("Apache|PUBLIC DOMAIN|MIT-0")

/** Lists every library of the backend with its license, for [LicenseFile]. */
class LibraryList(
    /** The license texts that libraries forgot to put into their jar, each named after its library. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val missingTexts: File,
) : ReportRenderer {

    override fun render(data: ProjectData) {
        val folder = File((data.extension as LicenseReportExtension).absoluteOutputDir)
        val libraries = data.allDependencies.sorted().map { library(it, folder) }
        folder.resolve(NAME).writeText(Entry.toJson(libraries))
    }

    private fun library(module: ModuleData, folder: File): Entry {
        val name = "${module.group}:${module.name}"
        val licenses = module.poms.flatMap { it.licenses }.mapNotNull { it.name }.distinct().sorted()
        val texts = module.licenseFiles.flatMap { it.fileDetails }.map { folder.resolve(it.file).readText() } +
            listOf(missingTexts.resolve("${module.group}.${module.name}.txt")).filter { it.exists() }.map { it.readText() }
        if (texts.isEmpty() && licenses.none { it.contains(NEEDS_NO_OWN_TEXT) }) {
            throw GradleException("$name has no license text in its jar. Put it into $missingTexts.")
        }
        return Entry(name, module.version, licenses, texts)
    }

    companion object {
        const val NAME = "libraries.json"
    }
}
