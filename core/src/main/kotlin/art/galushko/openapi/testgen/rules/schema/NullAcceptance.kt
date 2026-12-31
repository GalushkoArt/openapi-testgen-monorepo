package art.galushko.openapi.testgen.rules.schema

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetSchemaFromRef
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.Schema
import java.util.IdentityHashMap

/**
 * Tells whether a schema accepts `null`: by its own keywords, through any `oneOf`/`anyOf` branch, or through its `allOf` conjuncts when
 * none of them rejects it.
 *
 * Where a schema is ambiguous, `null` counts as accepted: a missing negative case costs less than one that expects an error for a valid
 * request.
 */
internal class NullAcceptance(private val openAPI: OpenAPI) {

    fun acceptsNull(schema: Schema<*>): Boolean = when (verdictOf(schema, IdentityHashMap())) {
        Verdict.ACCEPTS -> true
        Verdict.REJECTS -> false
        // OpenAPI 3.1 follows JSON Schema, where a missing `type` admits `null`; in 3.0 only `nullable: true` does.
        Verdict.SILENT -> schema.specVersion == SpecVersion.V31
    }

    /** [SILENT] schemas, such as a description or `maxLength` alone, leave the answer to the schemas they are combined with. */
    private enum class Verdict { ACCEPTS, REJECTS, SILENT }

    /** Compositions may refer back to themselves, so a schema stays [Verdict.SILENT] in [known] while its own verdict is worked out. */
    private fun verdictOf(schema: Schema<*>, known: MutableMap<Schema<*>, Verdict>): Verdict {
        known[schema]?.let { return it }
        known[schema] = Verdict.SILENT
        val unions = listOf(verdictsOf(schema.oneOf, known), verdictsOf(schema.anyOf, known)).filter { it.isNotEmpty() }
        val conjuncts = verdictsOf(schema.allOf, known)
        val verdict = when {
            negatesNullType(schema) -> Verdict.REJECTS
            declaresNull(schema) -> Verdict.ACCEPTS
            !schema.types.isNullOrEmpty() -> Verdict.REJECTS
            unions.any { Verdict.ACCEPTS in it } -> Verdict.ACCEPTS
            Verdict.REJECTS in conjuncts -> Verdict.REJECTS
            Verdict.ACCEPTS in conjuncts -> Verdict.ACCEPTS
            limitsValues(schema) || unions.any { branches -> branches.all { it == Verdict.REJECTS } } -> Verdict.REJECTS
            else -> Verdict.SILENT
        }
        known[schema] = verdict
        return verdict
    }

    private fun verdictsOf(schemas: List<Schema<*>>?, known: MutableMap<Schema<*>, Verdict>): List<Verdict> =
        schemas.orEmpty().map { verdictOf(tryGetSchemaFromRef(it, openAPI), known) }

    /** Any other `not` is ignored: `not: {type: integer}` admits `null`, and further keywords next to a negated `null` may exclude it. */
    private fun negatesNullType(schema: Schema<*>): Boolean =
        schema.not?.let { tryGetSchemaFromRef(it, openAPI).types } == setOf("null")

    private fun declaresNull(schema: Schema<*>): Boolean =
        schema.nullable == true || schema.types?.contains("null") == true || schema.specVersion == SpecVersion.V31 && listsNull(schema)

    /** The parser adds the type of the other values to an untyped `enum`, so a type next to a listed `null` proves nothing. */
    private fun limitsValues(schema: Schema<*>): Boolean =
        !listsNull(schema) && (schema.type != null || schema.enum != null || schema.const != null || schema.`$ref` != null)

    private fun listsNull(schema: Schema<*>): Boolean = schema.enum?.contains(null) == true
}
