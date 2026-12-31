package art.galushko.openapi.testgen.generation

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.PathItem.HttpMethod
import org.slf4j.LoggerFactory

/**
 * Distinct suite names for operations whose default names collide.
 *
 * A suite is named after its `operationId`, or `method path` when that is missing or blank. Writers key suites by that name, so of two
 * operations with the same name only one suite would survive, and merging would mix one operation into the file of the other.
 * None of them keeps the shared name, so their order in the specification does not matter, and an existing suite with that name goes
 * to none of them.
 * Names are assigned over the whole specification, so operation filters do not change them.
 */
internal class OperationNames private constructor(private val renamed: Map<Pair<String, HttpMethod>, String>) {

    /** Returns [defaultName], or the replacement when another operation has that name too. */
    fun nameOf(path: String, method: HttpMethod, defaultName: String?): String? {
        val name = renamed[path to method] ?: return defaultName
        log.warn("Operation name '{}' is used more than once; the suite of {} {} is named '{}'", defaultName, method, path, name)
        return name
    }

    companion object {
        private val log = LoggerFactory.getLogger(OperationNames::class.java)

        fun of(openAPI: OpenAPI): OperationNames {
            val operations = openAPI.paths.orEmpty().flatMap { (path, pathItem) ->
                pathItem.readOperationsMap().map { (method, operation) ->
                    Triple(path, method, operation.operationId.takeUnless { it.isNullOrBlank() } ?: fallbackName(path, method))
                }
            }
            val operationsByName = operations.groupBy { (_, _, name) -> name }
            // A replacement must not be a shared name either: an existing file may hold another operation under it.
            val used = operationsByName.keys.toHashSet()
            return OperationNames(
                operationsByName.values.filter { it.size > 1 }.flatten().associate { (path, method, _) ->
                    val fallback = fallbackName(path, method)
                    (path to method) to generateSequence(1) { it + 1 }.map { if (it == 1) fallback else "$fallback #$it" }.first(used::add)
                }
            )
        }

        private fun fallbackName(path: String, method: HttpMethod): String = "${method.name.lowercase()} $path"
    }
}
