package art.galushko.openapi.testgen.example.openapi

import art.galushko.openapi.testgen.example.util.CombinationBudget
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.media.Schema

/**
 * Options controlling how composed schemas are merged.
 *
 * @property maxMergedSchemaDepth maximum depth for composed schema merging (allOf/anyOf/oneOf)
 */
public data class SchemaMergerOptions(
    public val maxMergedSchemaDepth: Int = DEFAULT_MAX_MERGED_SCHEMA_DEPTH,
) {
    init {
        require(maxMergedSchemaDepth > 0) {
            "maxMergedSchemaDepth must be positive, was $maxMergedSchemaDepth"
        }
    }

    public companion object {
        public const val DEFAULT_MAX_MERGED_SCHEMA_DEPTH: Int = 50
    }
}

/**
 * Merges composed schemas (allOf/anyOf/oneOf) and produces flat schema combinations
 * for validation and example generation.
 *
 * This component does not resolve `$ref` automatically; callers provide a resolve function when needed.
 *
 * @param options configuration controlling merge behavior (e.g., max depth)
 */
public class SchemaMerger(
    private val options: SchemaMergerOptions = SchemaMergerOptions(),
) {

    /**
     * Merges a schema with its allOf/anyOf/oneOf subschemas into a single flat schema,
     * resolving `$ref` schemas against the components of [openAPI].
     *
     * @param input the source schema containing composed subschemas
     * @param openAPI OpenAPI document providing component definitions for `$ref` resolution
     * @return merged schema with all subschema constraints applied
     */
    public fun mergeWithSubSchemas(input: Schema<*>, openAPI: OpenAPI): Schema<*> =
        mergeWithSubSchemas(input, depth = 0, visitedRefs = mutableSetOf()) {
            SchemaTypeHelpers.tryGetSchemaFromRef(it, openAPI)
        }

    /**
     * Merges a schema with its allOf/anyOf/oneOf subschemas into a single flat schema.
     *
     * @param input the source schema containing composed subschemas
     * @param depth current recursion depth for cycle protection
     * @param visitedRefs mutable set tracking visited `$ref` pointers to prevent infinite loops
     * @param resolve function to dereference `$ref` schemas
     * @return merged schema with all subschema constraints applied
     */
    @JvmOverloads
    public fun mergeWithSubSchemas(
        input: Schema<*>,
        depth: Int,
        visitedRefs: MutableSet<String>,
        resolve: (Schema<*>) -> Schema<*> = { it },
    ): Schema<*> = SubschemaMerge(options.maxMergedSchemaDepth, resolve)
        .mergeWithSubschemas(input, depth, visitedRefs, activePath = newIdentitySet())
        .value

    /**
     * Expands a schema with oneOf/anyOf into all possible flat combinations.
     *
     * For schemas with `oneOf: [A, B]` and `anyOf: [C, D]`, this produces the Cartesian product
     * of valid combinations, each merged into a standalone schema.
     *
     * @param schema the schema to expand
     * @param depth current recursion depth
     * @param visitedRefs mutable set tracking visited `$ref` pointers
     * @param budget optional budget to limit combinatorial explosion
     * @param resolve function to dereference `$ref` schemas
     * @return list of flat schemas representing all valid combinations
     */
    @JvmOverloads
    public fun getSchemaFlatCombinations(
        schema: Schema<*>,
        depth: Int = 0,
        visitedRefs: MutableSet<String> = mutableSetOf(),
        budget: CombinationBudget? = null,
        resolve: (Schema<*>) -> Schema<*> = { it },
    ): List<Schema<*>> = FlatCombinations(options.maxMergedSchemaDepth, budget, resolve).expand(schema, depth, visitedRefs).value

    /**
     * Returns a copy of [schema] without multi-branch `oneOf`/`anyOf` at the top level and inside its `allOf`
     * conjuncts (recursively, resolving `$ref` conjuncts), or the same instance when there is nothing to remove.
     *
     * Properties and array items are left untouched: nested schemas are handled at their own level.
     * A value that violates one branch may satisfy another, so negative-case generation mutates only the
     * constraints shared by the whole schema until whole-schema validation is available.
     *
     * @param schema the schema to inspect (already dereferenced)
     * @param resolve function to dereference `$ref` conjuncts
     */
    @JvmOverloads
    public fun withoutUnionBranches(schema: Schema<*>, resolve: (Schema<*>) -> Schema<*> = { it }): Schema<*> =
        UnionBranchRemoval(options.maxMergedSchemaDepth, resolve).strip(schema, depth = 0).value

    /**
     * Returns every combination of one `anyOf` and one `oneOf` branch of [schema], without the branches in [visitedRefs].
     *
     * A schema without unions has one empty combination.
     */
    public fun getOneOfAnyOfCombinations(schema: Schema<*>, visitedRefs: MutableSet<String>): List<List<Schema<*>>> =
        buildList { forEachUnionChoice(schema, visitedRefs, ::add) }

    /**
     * Merges multiple schemas into a single target schema by combining their constraints.
     *
     * Constraints are combined using "meet" semantics:
     * - Numeric bounds: tighter bounds win (max of minimums, min of maximums)
     * - Enums: intersection of allowed values
     * - Required fields: union
     * - Properties: merged recursively via allOf when conflicting
     *
     * @param source the base schema providing structure and initial constraints
     * @param schemasToMerge list of schemas whose constraints should be merged
     * @param depth current recursion depth for cycle protection
     * @param visitedRefs mutable set tracking visited `$ref` pointers
     * @param resolve function to dereference `$ref` schemas
     * @return new schema with all constraints merged
     */
    public fun merge(
        source: Schema<*>,
        schemasToMerge: List<Schema<*>>,
        depth: Int,
        visitedRefs: MutableSet<String>,
        resolve: (Schema<*>) -> Schema<*>,
    ): Schema<*> = SubschemaMerge(options.maxMergedSchemaDepth, resolve)
        .merge(source, schemasToMerge, depth, visitedRefs, activePath = newIdentitySet())
        .value
}
