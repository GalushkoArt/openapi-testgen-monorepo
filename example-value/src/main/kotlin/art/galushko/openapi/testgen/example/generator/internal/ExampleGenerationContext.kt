package art.galushko.openapi.testgen.example.generator.internal

import art.galushko.openapi.testgen.example.generator.SchemaExampleValueGeneratorOptions
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.media.Schema

/**
 * Traversal state that is passed through the recursive calls of example generation.
 *
 * @property name the parameter or property name (used in error messages)
 * @property openAPI the OpenAPI specification for resolving references
 * @property depth current recursion depth (incremented on nested schema traversal)
 * @property visitedRefs mutable set tracking visited $ref paths to detect circular references
 * @property variationIndex index used to generate varied values (for unique items, etc.)
 * @property options configuration options controlling generation behavior
 * @property addedOptional schemas of the enclosing optional properties that were added only to reach `minProperties`
 * @property addedValueLimit limit shared by all values inside the outermost of [addedOptional]
 */
internal data class ExampleGenerationContext(
    val name: String,
    val openAPI: OpenAPI,
    val options: SchemaExampleValueGeneratorOptions,
    val depth: Int = 0,
    val visitedRefs: MutableSet<String> = mutableSetOf(),
    val variationIndex: Int = 0,
    val addedOptional: List<Schema<*>> = emptyList(),
    val addedValueLimit: AddedValueLimit? = null,
) {
    fun isDepthAllowed(): Boolean = depth <= options.maxExampleDepth

    fun descend(): ExampleGenerationContext = copy(depth = depth + 1)

    /** Registers a `$ref` as visited for circular reference detection. */
    fun registerVisited(ref: String?) {
        ref?.let { visitedRefs.add(it) }
    }

    /** Context of a property, which must not see the references visited by its siblings. */
    fun descendWithCopiedVisitedRefs(newName: String): ExampleGenerationContext =
        copy(name = newName, depth = depth + 1, visitedRefs = visitedRefs.toMutableSet())

    /** Context of an array item, which must not see the references visited by its siblings. */
    fun copyVisitedRefsWithVariation(newVariationIndex: Int): ExampleGenerationContext =
        copy(visitedRefs = visitedRefs.toMutableSet(), variationIndex = newVariationIndex)
}
