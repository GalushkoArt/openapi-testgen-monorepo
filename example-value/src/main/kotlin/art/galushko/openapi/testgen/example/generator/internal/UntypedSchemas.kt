package art.galushko.openapi.testgen.example.generator.internal

import io.swagger.v3.oas.models.SpecVersion
import io.swagger.v3.oas.models.media.Schema

/**
 * In OpenAPI 3.1 a schema without a type accepts every JSON type; the empty object is its neutral example, unless the schema
 * demands properties.
 */
internal fun acceptsAnyType(schema: Schema<*>): Boolean =
    schema.specVersion == SpecVersion.V31 && schema.types.isNullOrEmpty() && schema.type == null && schema.`$ref` == null &&
        schema.required.isNullOrEmpty() && (schema.minProperties ?: 0) == 0
