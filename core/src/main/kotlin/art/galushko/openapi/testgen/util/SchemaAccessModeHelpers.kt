package art.galushko.openapi.testgen.util

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.isReadOnly
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.media.Schema

/**
 * Returns true when [property] is `readOnly` (directly, through its `$ref`, or through an `allOf` conjunct).
 *
 * OpenAPI states that readOnly properties SHOULD NOT be sent in requests and MAY be omitted from
 * required properties of a request payload, so request-side rules must not mutate them.
 */
internal fun isReadOnlyProperty(property: Schema<*>?, openAPI: OpenAPI): Boolean =
    property != null && isReadOnly(property, openAPI)

/**
 * Names from [required] whose property schema is not `readOnly`, preserving declaration order.
 */
internal fun writableRequiredProperties(schema: Schema<*>, openAPI: OpenAPI): List<String> {
    val required = schema.required.orEmpty()
    val properties = schema.properties.orEmpty()
    return required.filterNot { isReadOnlyProperty(properties[it], openAPI) }
}
