package art.galushko.openapi.testgen.cli

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.util.jar.JarFile

@DisplayName("Swagger Native Image Reflection & Resource Config Drift Guard")
internal class SwaggerNativeReflectConfigTest {
    private val objectMapper = jacksonObjectMapper()

    @Test
    @DisplayName("registers every Swagger v1/v3 model, mixin, serializer, and parser ServiceLoader class with full reflection flags")
    fun shouldRegisterAllSwaggerClassesWithFullReflectionFlags() {
        val entries = loadSwaggerReflectConfig()
        assertEquals(
            entries.map { it.name }.sorted(),
            entries.map { it.name },
            "Swagger reflect-config.json entries must stay deterministically sorted by name",
        )

        val entriesByName = entries.associateBy { it.name }
        assertEquals(entries.size, entriesByName.size, "Duplicate entries found in swagger reflect-config.json")

        val expectedClasses = collectExpectedSwaggerClasses()
        val missing = expectedClasses - entriesByName.keys
        assertEquals(
            emptySet<String>(),
            missing,
            "Missing Swagger classes in $SWAGGER_REFLECT_CONFIG_RESOURCE: $missing",
        )

        val incompleteFlags = expectedClasses.filter { className ->
            val entry = entriesByName.getValue(className)
            !entry.allDeclaredConstructors ||
                !entry.allPublicMethods ||
                !entry.allDeclaredMethods ||
                !entry.allDeclaredFields
        }
        assertEquals(
            emptyList<String>(),
            incompleteFlags,
            "Entries missing full reflection flags in $SWAGGER_REFLECT_CONFIG_RESOURCE: $incompleteFlags",
        )

        val unexpectedCompat = entriesByName.keys.filter { name ->
            COMPAT_EXCLUDED_PACKAGES.any { excluded -> name.startsWith(excluded) }
        }
        assertEquals(
            emptyList<String>(),
            unexpectedCompat,
            "Swagger 1.2 compat classes must not be registered in $SWAGGER_REFLECT_CONFIG_RESOURCE: $unexpectedCompat",
        )

        val extra = entriesByName.keys - expectedClasses
        assertEquals(
            emptySet<String>(),
            extra,
            "Stale or unexpected entries in $SWAGGER_REFLECT_CONFIG_RESOURCE: $extra",
        )
    }

    @Test
    @DisplayName("registers Swagger v3 SwaggerParserExtension service file in resource-config.json")
    fun shouldRegisterSwaggerV3ParserExtensionServiceResource() {
        val resourceConfig = loadResourceConfig()
        val patterns = resourceConfig.resources.includes.map { it.pattern }
        val expectedPattern = "\\Q$SWAGGER_V3_PARSER_EXTENSION_SERVICE\\E"
        assertTrue(
            expectedPattern in patterns,
            "Expected $SWAGGER_V3_PARSER_EXTENSION_SERVICE in $RESOURCE_CONFIG_RESOURCE",
        )
    }

    private fun collectExpectedSwaggerClasses(): Set<String> {
        val expected = sortedSetOf<String>()

        // 1. Swagger v1 models from swagger-models v1 JAR only (excludes swagger-compat-spec-parser)
        expected += scanJarForAnchorClass(
            anchorClassName = "io.swagger.models.Swagger",
            predicate = { it.startsWith("io.swagger.models.") },
        )

        // 2. Swagger v3 models from swagger-models v3 JAR
        expected += scanJarForAnchorClass(
            anchorClassName = "io.swagger.v3.oas.models.OpenAPI",
            predicate = { it.startsWith("io.swagger.v3.oas.models.") },
        )

        // 3. Swagger v3 Jackson mixins and serializers/deserializers from swagger-core v3 JAR
        expected += scanJarForAnchorClass(
            anchorClassName = "io.swagger.v3.core.jackson.SwaggerModule",
            predicate = { className ->
                className.startsWith("io.swagger.v3.core.jackson.mixin.") ||
                    isDirectPackageSerializerOrDeserializer(className, "io.swagger.v3.core.jackson.")
            },
        )

        // 4. Swagger v1 Jackson mixins and serializers/deserializers from swagger-core v1 JAR
        expected += scanJarForAnchorClass(
            anchorClassName = "io.swagger.jackson.SwaggerModule",
            predicate = { className ->
                className.startsWith("io.swagger.jackson.mixin.") ||
                    isDirectPackageSerializerOrDeserializer(className, "io.swagger.jackson.")
            },
        )

        // 5. ServiceLoader parser, converter, and dereferencer implementations
        SERVICE_LOADER_CLASSES.forEach { className ->
            Class.forName(className, false, this::class.java.classLoader)
            expected += className
        }

        return expected
    }

    private fun scanJarForAnchorClass(
        anchorClassName: String,
        predicate: (String) -> Boolean,
    ): Set<String> {
        val anchorClass = Class.forName(anchorClassName, false, this::class.java.classLoader)
        val location = requireNotNull(anchorClass.protectionDomain?.codeSource?.location) {
            "Could not resolve JAR location for $anchorClassName"
        }
        val jarPath = Path.of(location.toURI())
        val matched = sortedSetOf<String>()
        JarFile(jarPath.toFile()).use { jar ->
            val entries = jar.entries()
            while (entries.hasMoreElements()) {
                val entryName = entries.nextElement().name
                val className = extractNamedClassName(entryName)
                if (className != null && predicate(className)) {
                    matched += className
                }
            }
        }
        assertTrue(matched.isNotEmpty(), "Expected matching classes in $jarPath for anchor $anchorClassName")
        return matched
    }

    private fun extractNamedClassName(entryName: String): String? {
        if (!entryName.endsWith(".class") ||
            entryName.endsWith("package-info.class") ||
            entryName.endsWith("module-info.class")
        ) {
            return null
        }
        val className = entryName.removeSuffix(".class").replace('/', '.')
        return className.takeUnless(::isAnonymousClass)
    }

    private fun isDirectPackageSerializerOrDeserializer(className: String, packagePrefix: String): Boolean {
        if (!className.startsWith(packagePrefix)) return false
        val remainder = className.removePrefix(packagePrefix)
        if ('.' in remainder) return false
        return remainder.endsWith("Serializer") || remainder.endsWith("Deserializer")
    }

    private fun isAnonymousClass(className: String): Boolean =
        className.split('$').drop(1).any { segment -> segment.isNotEmpty() && segment.all(Char::isDigit) }

    private fun loadSwaggerReflectConfig(): List<ReflectConfigEntry> {
        val stream = requireNotNull(this::class.java.classLoader.getResourceAsStream(SWAGGER_REFLECT_CONFIG_RESOURCE)) {
            "Missing native-image resource: $SWAGGER_REFLECT_CONFIG_RESOURCE"
        }
        return stream.use { objectMapper.readValue(it) }
    }

    private fun loadResourceConfig(): ResourceConfigDocument {
        val stream = requireNotNull(this::class.java.classLoader.getResourceAsStream(RESOURCE_CONFIG_RESOURCE)) {
            "Missing native-image resource: $RESOURCE_CONFIG_RESOURCE"
        }
        return stream.use { objectMapper.readValue(it) }
    }

    private data class ReflectConfigEntry(
        val name: String,
        val allDeclaredConstructors: Boolean = false,
        val allPublicMethods: Boolean = false,
        val allDeclaredMethods: Boolean = false,
        val allDeclaredFields: Boolean = false,
    )

    private data class ResourceConfigDocument(
        val resources: ResourceIncludes,
        val bundles: List<Any> = emptyList(),
    )

    private data class ResourceIncludes(
        val includes: List<ResourcePattern>,
    )

    private data class ResourcePattern(
        val pattern: String,
    )

    private companion object {
        const val SWAGGER_REFLECT_CONFIG_RESOURCE =
            "META-INF/native-image/art.galushko.openapi.testgen.swagger/reflect-config.json"
        const val RESOURCE_CONFIG_RESOURCE =
            "META-INF/native-image/art.galushko.openapi.testgen/resource-config.json"
        const val SWAGGER_V3_PARSER_EXTENSION_SERVICE =
            "META-INF/services/io.swagger.v3.parser.core.extensions.SwaggerParserExtension"

        val SERVICE_LOADER_CLASSES = listOf(
            "io.swagger.parser.Swagger20Parser",
            "io.swagger.parser.SwaggerCompatConverter",
            "io.swagger.v3.parser.OpenAPIV3Parser",
            "io.swagger.v3.parser.converter.SwaggerConverter",
            "io.swagger.v3.parser.reference.OpenAPIDereferencer31",
        )

        val COMPAT_EXCLUDED_PACKAGES = listOf(
            "io.swagger.models.apideclaration.",
            "io.swagger.models.resourcelisting.",
            "io.swagger.models.reader.",
        )
    }
}
