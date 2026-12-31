package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.media.Schema

internal fun hasSubschemas(input: Schema<*>): Boolean =
    input.allOf?.isNotEmpty() == true || input.anyOf?.isNotEmpty() == true || input.oneOf?.isNotEmpty() == true

internal fun subschemasOf(schema: Schema<*>): List<Schema<*>> =
    schema.allOf.orEmpty() + schema.oneOf.orEmpty() + schema.anyOf.orEmpty()

internal fun withoutSubschemas(schema: Schema<*>): Schema<*> {
    if (!hasSubschemas(schema)) return schema
    val copy = SchemaShallowCopy.copy(schema)
    copy.allOf = null
    copy.anyOf = null
    copy.oneOf = null
    return copy
}

internal fun isUnvisited(schema: Schema<*>, visitedRefs: Set<String>): Boolean =
    schema.`$ref`?.let { it !in visitedRefs } ?: true

/**
 * Calls [action] for every choice of one `anyOf` branch and one `oneOf` branch, all `oneOf` branches of an `anyOf` branch first.
 * The choices are not collected, so that a budget can stop a large product early.
 *
 * With no `anyOf` branch to choose, a missing `oneOf` gives one empty choice, but a `oneOf` with only visited branches gives none.
 */
internal inline fun forEachUnionChoice(schema: Schema<*>, visitedRefs: Set<String>, action: (List<Schema<*>>) -> Unit) {
    val anyOfs = schema.anyOf.orEmpty().filter { isUnvisited(it, visitedRefs) }
    val oneOfs = schema.oneOf.orEmpty().filter { isUnvisited(it, visitedRefs) }
    when {
        anyOfs.isEmpty() && schema.oneOf.isNullOrEmpty() -> action(emptyList())
        anyOfs.isEmpty() -> oneOfs.forEach { action(listOf(it)) }
        oneOfs.isEmpty() -> anyOfs.forEach { action(listOf(it)) }
        else -> anyOfs.forEach { anyOf -> oneOfs.forEach { oneOf -> action(listOf(anyOf, oneOf)) } }
    }
}
