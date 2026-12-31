package art.galushko.openapi.testgen.generator.template

import art.galushko.openapi.testgen.example.openapi.ExampleValueNormalizer
import art.galushko.openapi.testgen.example.util.APPLICATION_JSON
import art.galushko.openapi.testgen.generator.writer.AtomicFileWriter
import art.galushko.openapi.testgen.model.TestCase
import art.galushko.openapi.testgen.model.TestSuite
import art.galushko.openapi.testgen.spi.ArtifactGenerator
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.github.mustachejava.DefaultMustacheFactory
import com.github.mustachejava.Mustache
import org.slf4j.LoggerFactory
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.StringReader

/** Renders one test class per operation with the Mustache templates of the configured template set. */
internal class TemplateArtifactGenerator(
    private val outputDir: File,
    optionMap: Map<String, Any?>,
) : ArtifactGenerator {

    private val jsonMapper = ObjectMapper()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
    private val templateCache = mutableMapOf<String, Mustache>()
    private val options: TemplateArtifactGeneratorOptions = transformAndValidateTemplateOptions(optionMap)
    private val resolvedClassTemplatePath: String = options.resolveClassTemplatePath()
    private val classSuffix: String = options.templateVariables["classSuffix"] as? String ?: "Test"
    private val methodPrefix: String = options.templateVariables["methodPrefix"] as? String ?: ""
    private val methodSuffix: String = options.templateVariables["methodSuffix"] as? String ?: ""
    private val operationByFileName = mutableMapOf<String, String>()

    override fun generateTests(testSuite: TestSuite): Unit = generateTests(listOf(testSuite))

    /**
     * Operation names that differ only in characters dropped by [camelCaseName] (`get-user` and `get_user`) lead to the same file,
     * and so do all names when `outputFileNamePattern` has no `{{className}}`.
     * Such collisions are found before the first file is written, so a failed run leaves no partial output.
     */
    override fun generateTests(testSuites: List<TestSuite>) {
        val suiteByFileName = linkedMapOf<String, TestSuite>()
        for (suite in testSuites) {
            val fileName = options.resolveOutputFileName(generateClassName(suite))
            val operation = suite.operationName ?: "${suite.method} ${suite.path}"
            val previous = operationByFileName.putIfAbsent(fileName, operation)
            check(previous == null || previous == operation) {
                "Output file collision: operations '$previous' and '$operation' both generate '$fileName'. $COLLISION_ADVICE"
            }
            // A later call may generate the same operation again; within one call the second suite would overwrite the first.
            check(suiteByFileName.put(fileName, suite) == null) {
                "Output file collision: two operations named '$operation' both generate '$fileName'. $COLLISION_ADVICE"
            }
        }
        suiteByFileName.forEach(::generateClass)
    }

    private fun generateClass(outputFileName: String, testSuite: TestSuite) {
        val className = generateClassName(testSuite)
        log.info(
            "Generating artifacts for {} test cases using template set '{}'",
            testSuite.testCases.size,
            options.templateSet,
        )

        val outputFile = File(outputDir, outputFileName)

        // Handle write mode before building contexts or rendering the template
        if (options.writeMode == WriteMode.SKIP_IF_EXISTS && outputFile.exists()) {
            log.info("Skipping generation of {} as file already exists", outputFile.absolutePath)
            return
        }

        val classTemplate = loadTemplate(resolvedClassTemplatePath)
        val classContext = createClassTemplateContext(testSuite, className)
        val disabled = classContext.methods.count { it.disabledReason != null }
        if (disabled > 0) {
            log.warn(
                "{} of {} test methods in {} are generated as @Disabled: their request body needs manual serialization",
                disabled, classContext.methods.size, className,
            )
        }

        AtomicFileWriter.write(outputFile) { tmpFile ->
            BufferedWriter(
                OutputStreamWriter(FileOutputStream(tmpFile), Charsets.UTF_8),
                TEMPLATE_WRITE_BUFFER_SIZE,
            ).use { writer ->
                classTemplate.execute(writer, classContext).flush()
            }
        }
        log.info("Generated {} artifact: {}", options.templateSet, className)
    }

    private fun generateClassName(testSuite: TestSuite): String {
        val baseName = testSuite.operationName ?: extractNameFromPath(testSuite.path)
        return sanitizeClassName(baseName, classSuffix)
    }

    private fun extractNameFromPath(path: String): String {
        return path.trim('/')
            .split('/')
            .filter { it.isNotBlank() && !it.contains('{') } // Remove path parameters
            .joinToString("") { it.replaceFirstChar { c -> c.uppercaseChar() } }
            .ifEmpty { "ApiTest" }
    }

    private fun createClassTemplateContext(testSuite: TestSuite, className: String): GenericClassTemplateContext {
        val usedMethodNames = HashSet.newHashSet<String>(testSuite.testCases.size)
        val nextSuffixByBaseName = HashMap<String, Int>()
        val bodyPlanner = BodyPlanner(jsonMapper)
        val methodContexts = testSuite.testCases.map { testCase ->
            createMethodTemplateContext(
                testCase = testCase,
                methodName = uniqueMethodName(generateMethodName(testCase), usedMethodNames, nextSuffixByBaseName),
                bodyPlanner = bodyPlanner,
            )
        }

        return GenericClassTemplateContext(
            className = className,
            operationName = testSuite.operationName ?: "UnknownOperation",
            operationPath = testSuite.path,
            methods = methodContexts,
            customVariables = options.templateVariables,
            fileHeaderComment = options.fileHeaderComment,
            springBootTest = options.springBootTest,
            useJackson3 = options.useJackson3,
        )
    }

    /** Distinct case names can collapse to one identifier (`a-b` and `a b`); number the later ones. */
    private fun uniqueMethodName(
        baseName: String,
        used: MutableSet<String>,
        nextSuffixByBaseName: MutableMap<String, Int>,
    ): String {
        if (used.add(baseName)) return baseName
        var suffix = nextSuffixByBaseName[baseName] ?: 2
        while (!used.add(baseName + suffix)) suffix++
        nextSuffixByBaseName[baseName] = suffix + 1
        return baseName + suffix
    }

    private fun createMethodTemplateContext(
        testCase: TestCase,
        methodName: String,
        bodyPlanner: BodyPlanner,
    ): GenericMethodTemplateContext {
        val requestBodyMediaType = testCase.requestBodyMediaType ?: APPLICATION_JSON.takeIf { isDefaultJsonBodyMethod(testCase.method) }
        val requestBody = testCase.body?.let { bodyPlanner.planRequestBody(it, requestBodyMediaType) }
        val responseBody = testCase.expectedBody?.let {
            bodyPlanner.planResponseBody(it, testCase.expectedBodyKind, testCase.responseBodyMediaType)
        }
        val needsReview = testCase.needToComplete || requestBody?.manualComment != null || responseBody?.manualComment != null

        return GenericMethodTemplateContext(
            methodName = methodName,
            testCaseName = testCase.name,
            description = testCase.name,
            httpMethod = testCase.method.lowercase(),
            path = testCase.path,
            expectedStatusCode = testCase.expectedStatusCode,
            headers = testCase.headers.map { (key, value) -> paramContext(key, value) },
            pathParams = testCase.pathParams.map { (key, value) -> paramContext(key, value) },
            queryParams = testCase.queryParams.flatMap { (key, value) -> queryParamContexts(key, value) },
            cookies = testCase.cookie.map { (key, value) -> paramContext(key, value) },
            requestBody = requestBody?.body,
            requestBodyMediaType = requestBodyMediaType,
            expectedResponseBody = responseBody?.body,
            responseBodyMediaType = testCase.responseBodyMediaType,
            assertJsonResponseBody = responseBody?.assertJson == true,
            requestBodyTodoComment = requestBody?.manualComment,
            responseAssertionTodoComment = responseBody?.manualComment,
            needToComplete = testCase.needToComplete,
            notes = listOfNotNull(TODO_NOTE.takeIf { needsReview }, responseBody?.exampleComment),
            customVariables = options.templateVariables,
            disabledReason = requestBody?.manualComment?.let {
                escapeStringLiteral(
                    "Request body for media type '${requestBodyMediaType ?: "unknown"}' needs manual serialization; " +
                        "see the TODO in the method body"
                )
            },
        )
    }

    /** A list becomes one parameter per item. */
    private fun queryParamContexts(key: String, value: Any): List<GenericParamContext> = when (value) {
        is ArrayNode -> value.map { paramContext(key, ExampleValueNormalizer.normalize(it) ?: "") }
        is List<*> -> value.map { paramContext(key, it ?: "") }
        else -> listOf(paramContext(key, value))
    }

    private fun paramContext(key: String, value: Any): GenericParamContext =
        GenericParamContext(key, formatScalar(value) ?: jsonMapper.writeValueAsString(value))

    private fun generateMethodName(testCase: TestCase): String {
        val baseName = camelCaseName(testCase.name, false)
        return sanitizeMethodName(methodPrefix + baseName + methodSuffix)
    }

    private fun loadTemplate(templatePath: String): Mustache {
        return templateCache.getOrPut(templatePath) {
            // Try to load from a custom directory first
            val customTemplateFile = options.customTemplateDir?.let { customDir ->
                File(customDir, templatePath).takeIf { it.exists() }
                    ?: throw IllegalStateException("Custom template not found: $customDir/$templatePath")
            }
            try {
                if (customTemplateFile != null) {
                    log.debug("Loading custom template from: {}", customTemplateFile.absolutePath)
                    val mf = DefaultMustacheFactory(File(options.customTemplateDir))
                    mf.compile(templatePath)
                } else {
                    // Load from the classpath
                    val resourceStream = requireNotNull(this::class.java.classLoader.getResourceAsStream(templatePath)) {
                        "Template not found: $templatePath"
                    }

                    val templateContent = resourceStream.bufferedReader().use { it.readText() }
                    DefaultMustacheFactory().compile(StringReader(templateContent), templatePath)
                }
            } catch (e: Exception) {
                throw IllegalStateException("Failed to load template: $templatePath", e)
            }
        }
    }

    private companion object {
        private const val TEMPLATE_WRITE_BUFFER_SIZE = 32 * 1024
        private const val TODO_NOTE = "TODO: Review this generated case before relying on it as a fully automated test."
        private const val COLLISION_ADVICE =
            "Rename one operationId, or add {{className}} to outputFileNamePattern if it is missing there."
        private val log = LoggerFactory.getLogger(TemplateArtifactGenerator::class.java)
    }
}
