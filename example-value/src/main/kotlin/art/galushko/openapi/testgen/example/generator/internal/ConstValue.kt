package art.galushko.openapi.testgen.example.generator.internal

import art.galushko.openapi.testgen.example.openapi.ExampleValueNormalizer
import io.swagger.v3.oas.models.media.Schema

/** The value of `const`, unless `enum` excludes it: then it comes from a union branch that does not fit the rest of the schema. */
internal fun constValue(schema: Schema<*>): Any? {
    val value = ExampleValueNormalizer.normalize(schema.const, schema) ?: return null
    val allowed = schema.enum.orEmpty().map { jsonEqualityKey(ExampleValueNormalizer.normalize(it, schema)) }
    return value.takeIf { allowed.isEmpty() || jsonEqualityKey(value) in allowed }
}
