package art.galushko.openapi.testgen.filtering

import art.galushko.openapi.testgen.model.TestSuite
import org.slf4j.LoggerFactory

/**
 * Handles ignore configuration for paths, operations, and test cases.
 *
 * Supports wildcards and hierarchical filtering:
 * - Path level: ignore entire paths
 * - Operation level: ignore specific HTTP methods
 * - Test case level: ignore specific test case names
 */
internal class IgnoreConfigHandler(
    private val ignoreConfig: Map<String, Any> = emptyMap()
) {
    private val wildcardMethods: Map<String, Any?> = extractUppercaseMethodMap(WILDCARD)
        .filterNot { it.key == WILDCARD && it.value == WILDCARD }

    private val pathMethodMaps: Map<String, Map<String, Any?>> = if (ignoreConfig.isEmpty()) {
        emptyMap()
    } else {
        HashMap.newHashMap<String, Map<String, Any?>>(ignoreConfig.size).apply {
            for (path in ignoreConfig.keys) {
                if (path != WILDCARD) {
                    val methods = extractUppercaseMethodMap(path)
                    if (methods.isNotEmpty()) {
                        put(path, methods)
                    }
                }
            }
        }
    }

    public companion object {
        public const val WILDCARD: String = "*"
        private const val SET_LOOKUP_THRESHOLD = 4
        private val log = LoggerFactory.getLogger(IgnoreConfigHandler::class.java)
    }

    /**
     * Validates that paths in ignore config exist in the OpenAPI spec.
     * Logs warnings for non-existent paths.
     */
    public fun validatePathsExist(specPaths: Set<String>) {
        ignoreConfig.keys
            .filterNot { it == WILDCARD }
            .minus(specPaths)
            .forEach { path ->
                log.warn("{} path is not present in provided Open API spec", path)
            }
    }

    /**
     * Warns if wildcard *:*:* format is used (forbidden pattern).
     */
    public fun warnOnForbiddenWildcards() {
        (ignoreConfig[WILDCARD] as? Map<*, *>)?.let { wildcardMap ->
            if (wildcardMap[WILDCARD] == WILDCARD) {
                log.warn("Wildcard *:*:* format is forbidden and will be ignored")
            }
        }
    }

    /**
     * Checks if an entire path should be ignored.
     */
    public fun shouldIgnorePath(path: String): Boolean {
        return ignoreConfig[path] == WILDCARD
    }

    /**
     * Checks if a specific operation should be ignored.
     */
    public fun shouldIgnoreOperation(path: String, httpMethod: String): Boolean {
        return resolveMethodEntry(path, httpMethod) == WILDCARD
    }

    /**
     * Returns a list of test case names to ignore for a given path and operation.
     */
    public fun getIgnoredTestCaseNames(path: String, httpMethod: String): List<*>? {
        return resolveMethodEntry(path, httpMethod) as? List<*>
    }

    /**
     * Filters test cases from the suite based on ignored configuration.
     */
    public fun filterTestCases(
        suite: TestSuite,
        ignoredNames: List<*>?
    ): TestSuite {
        if (ignoredNames.isNullOrEmpty()) return suite

        val lookup: Collection<*> = if (ignoredNames.size > SET_LOOKUP_THRESHOLD) {
            ignoredNames.toHashSet()
        } else {
            ignoredNames
        }
        val filtered = suite.testCases.filterNot { test -> test.name in lookup }
        return if (filtered.size == suite.testCases.size) suite else suite.copy(testCases = filtered)
    }

    private fun resolveMethodEntry(path: String, httpMethod: String): Any? {
        if (wildcardMethods.isEmpty() && pathMethodMaps.isEmpty()) return null
        val upperMethod = httpMethod.uppercase()
        // Wildcard methods take precedence over path-specific entries on key collision (matches pathSpecific + wildcardMethods).
        if (wildcardMethods.containsKey(upperMethod)) {
            return wildcardMethods[upperMethod]
        }
        return pathMethodMaps[path]?.get(upperMethod)
    }

    /**
     * Extracts method map for a specific path with uppercase keys.
     */
    private fun extractUppercaseMethodMap(path: String): Map<String, Any?> {
        val raw = ignoreConfig[path] as? Map<*, *> ?: return emptyMap()
        if (raw.isEmpty()) return emptyMap()
        val result = LinkedHashMap.newLinkedHashMap<String, Any?>(raw.size)
        for ((k, v) in raw) {
            if (k is String) {
                result[k.uppercase()] = v
            }
        }
        return result
    }
}


