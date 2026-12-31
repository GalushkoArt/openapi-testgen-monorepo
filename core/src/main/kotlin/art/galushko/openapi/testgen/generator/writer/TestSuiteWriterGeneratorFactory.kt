package art.galushko.openapi.testgen.generator.writer

import art.galushko.openapi.testgen.generator.ArtifactGeneratorFactory
import art.galushko.openapi.testgen.generator.GeneratorIds
import art.galushko.openapi.testgen.spi.ArtifactGenerator
import java.io.File

/** Creates a new [TestSuiteWriter] for each generation run, because a writer keeps the suites of its run. */
internal object TestSuiteWriterGeneratorFactory : ArtifactGeneratorFactory {
    override val id: String = GeneratorIds.TEST_SUITE_WRITER
    override val description: String = "Writes test suites to JSON/YAML files"

    override fun create(outputDir: File, options: Map<String, Any?>): ArtifactGenerator =
        TestSuiteWriter(outputDir, options)
}
