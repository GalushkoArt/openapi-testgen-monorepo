package art.galushko.openapi.testgen.example.openapi

import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.ComposedSchema
import io.swagger.v3.oas.models.media.JsonSchema
import io.swagger.v3.oas.models.media.MapSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.parser.util.SchemaTypeUtil

/** Combines a schema and its resolved subschemas into one new schema that accepts only what all of them accept. */
internal class ResolvedSchemaCombiner(private val resolve: (Schema<*>) -> Schema<*>) {

    /** Returns a schema with the annotations of [source] and the constraints of [source] and all [inputs]. */
    fun combine(source: Schema<*>, inputs: List<Schema<*>>): Schema<*> {
        val target = createTarget(source)
        val members = listOf(source) + inputs

        copyAnnotations(target, source)
        members.forEach { member -> member.extensions?.forEach { (name, value) -> target.addExtension(name, value) } }
        copyValues(target, source)
        InheritedExamples.copyMissing(target, source, inputs)
        combineConst(target, members)

        members.forEach { ScalarConstraintMerger.meet(target, it) }
        if (members.any { it.uniqueItems == true }) target.uniqueItems = true
        if (members.all { it.nullable == true }) target.nullable = true
        combineEnums(target, members)
        combineProperties(target, members)
        combineRequired(target, members)
        combineItems(target, members)
        combineAdditionalProperties(target, source, inputs)
        // Last, because a JsonSchema with `types` converts the string values that are assigned to it.
        combineTypes(target, source, inputs)
        return target
    }

    private fun copyAnnotations(target: Schema<Any?>, source: Schema<*>) {
        target.title = source.title
        target.description = source.description
        target.deprecated = source.deprecated
        target.discriminator = source.discriminator
        target.xml = source.xml
    }

    private fun copyValues(target: Schema<Any?>, source: Schema<*>) {
        if (source.defaultSetFlag || source.default != null) target.default = source.default
        if (source.exampleSetFlag || source.example != null) target.example = source.example
        if (source.examples != null) target.examples = source.examples
        target.defaultSetFlag = source.defaultSetFlag
        target.exampleSetFlag = source.exampleSetFlag
    }

    /** Takes the first `const` that fits the type of the target. The setter turns one that does not fit into null. */
    private fun combineConst(target: Schema<Any?>, members: List<Schema<*>>) {
        for (value in members.mapNotNull { it.const }) {
            if (target.const == null) target.setConst(value)
        }
    }

    /** Values that all members list. Members without a common value leave the target without an `enum`. */
    private fun combineEnums(target: Schema<Any?>, members: List<Schema<*>>) {
        val common = members.mapNotNull { it.enum }
            .map(SchemaEquivalence::distinctValues)
            .reduceOrNull(SchemaEquivalence::intersectValues)
        if (!common.isNullOrEmpty()) target.enum = common
    }

    private fun combineProperties(target: Schema<Any?>, members: List<Schema<*>>) {
        if (members.all { it.properties == null }) return
        val combined = LinkedHashMap<String, Schema<*>>()
        for (member in members) {
            member.properties?.forEach { (name, property) -> combined[name] = conjunction(combined[name], resolve(property), target.specVersion) }
        }
        target.properties = combined
    }

    private fun combineRequired(target: Schema<Any?>, members: List<Schema<*>>) {
        val names = members.flatMapTo(LinkedHashSet()) { it.required.orEmpty() }
        // Unlike the setter, `required(...)` keeps names that are not in `properties`.
        if (names.isNotEmpty()) target.required(ArrayList(names))
    }

    private fun combineItems(target: Schema<Any?>, members: List<Schema<*>>) {
        // A conjunct that was visited before is not among the members. An array needs its items all the same.
        val items = members.mapNotNull { it.items }
            .ifEmpty { members.flatMap { it.allOf.orEmpty() }.mapNotNull { resolve(it).items } }
        target.items = items.map(resolve).reduceOrNull { combined, next -> conjunction(combined, next, target.specVersion) }
    }

    private fun combineAdditionalProperties(target: Schema<Any?>, source: Schema<*>, inputs: List<Schema<*>>) {
        val initial = source.additionalProperties.let { if (it is Schema<*>) resolve(it) else it }
        target.additionalProperties = inputs.fold(initial) { combined, input ->
            val next = input.additionalProperties
            when {
                combined == false || next == false -> false
                next is Schema<*> -> conjunction(combined as? Schema<*>, resolve(next), target.specVersion)
                else -> combined
            }
        }
    }

    /** Uses the types of [source] when the types of all members have nothing in common. */
    private fun combineTypes(target: Schema<Any?>, source: Schema<*>, inputs: List<Schema<*>>) {
        val sourceTypes = if (target is JsonSchema) typeListOf(source) else source.type?.let(::setOf)
        val inputTypes = inputs.mapNotNull { if (hasTypeList(it)) typeListOf(it) else it.type?.let(::setOf) }
        val common = inputTypes.fold(sourceTypes) { combined, types -> combined?.intersect(types) ?: types }
        if (target is JsonSchema) {
            target.types = (common?.takeIf { it.isNotEmpty() } ?: sourceTypes)?.let(::LinkedHashSet)
        } else {
            common?.singleOrNull()?.let { target.type = it }
        }
    }

    private fun hasTypeList(schema: Schema<*>): Boolean = schema is JsonSchema || schema is ComposedSchema

    private fun typeListOf(schema: Schema<*>): Set<String>? = if (hasTypeList(schema)) schema.types else null

    /** Schemas that differ are only put into an `allOf`. It is merged when a value for that schema is needed. */
    private fun conjunction(first: Schema<*>?, second: Schema<*>, version: SpecVersion?): Schema<*> = when {
        first == null -> second
        SchemaEquivalence.areEquivalent(first, second) -> first
        else -> ComposedSchema().apply {
            specVersion = version
            allOf = listOf(first, second)
        }
    }

    private fun createTarget(source: Schema<*>): Schema<Any?> {
        val target = when {
            source is ArraySchema -> ArraySchema()
            source is MapSchema -> MapSchema()
            source.specVersion != SpecVersion.V30 -> JsonSchema()
            // The classes for these formats convert between text and bytes, which would encode the values of the source twice.
            source.type == SchemaTypeUtil.STRING_TYPE && source.format in BYTE_FORMATS -> Schema<Any?>().type(source.type)
            else -> SchemaTypeUtil.createSchema(source.type, source.format)
        }
        target.specVersion = source.specVersion
        target.format = source.format
        @Suppress("UNCHECKED_CAST")
        return target as Schema<Any?>
    }

    private companion object {
        private val BYTE_FORMATS = setOf(SchemaTypeUtil.BYTE_FORMAT, SchemaTypeUtil.BINARY_FORMAT)
    }
}
