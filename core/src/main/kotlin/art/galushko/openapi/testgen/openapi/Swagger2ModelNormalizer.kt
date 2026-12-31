package art.galushko.openapi.testgen.openapi

import art.galushko.openapi.testgen.example.openapi.SchemaTypeHelpers.tryGetParametersFromRef
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.parameters.CookieParameter
import io.swagger.v3.oas.models.parameters.HeaderParameter
import io.swagger.v3.oas.models.parameters.Parameter
import io.swagger.v3.oas.models.parameters.PathParameter
import io.swagger.v3.oas.models.parameters.QueryParameter

/**
 * Aligns the model that swagger-parser converts from Swagger 2.0 with the one it parses from OpenAPI 3:
 * no component map is `null`, parameters have the class of their location, and operations include the parameters of their path.
 */
internal object Swagger2ModelNormalizer {

    fun normalize(openAPI: OpenAPI) {
        with(openAPI.components) {
            schemas = schemas ?: linkedMapOf()
            parameters = parameters.orEmpty().mapValuesTo(LinkedHashMap()) { (_, parameter) -> typed(parameter) }
            requestBodies = requestBodies ?: linkedMapOf()
            responses = responses ?: linkedMapOf()
            examples = examples ?: linkedMapOf()
            securitySchemes = securitySchemes ?: linkedMapOf()
        }
        for (pathItem in openAPI.paths.values) {
            pathItem.parameters = pathItem.parameters?.map(::typed)
            for (operation in pathItem.readOperationsMap().values) {
                val own = operation.parameters.orEmpty().map(::typed)
                val ownIdentities = own.map { identityOf(it, openAPI) }
                val inherited = pathItem.parameters.orEmpty().filter { identityOf(it, openAPI) !in ownIdentities }
                operation.parameters = (inherited + own).ifEmpty { null }
            }
        }
    }

    /** The converter creates plain [Parameter]s, while providers and the valid case builder dispatch on the subclasses. */
    private fun typed(source: Parameter): Parameter {
        if (source.`$ref` != null) return source
        val target = when (source.`in`) {
            "query" -> QueryParameter()
            "path" -> PathParameter()
            "header" -> HeaderParameter()
            "cookie" -> CookieParameter()
            else -> return source
        }
        return target.apply {
            name = source.name
            description = source.description
            required = source.required
            deprecated = source.deprecated
            allowEmptyValue = source.allowEmptyValue
            style = source.style
            explode = source.explode
            allowReserved = source.allowReserved
            schema = source.schema
            examples = source.examples
            example = source.example
            content = source.content
            extensions = source.extensions
        }
    }

    /** Location and name, or the reference itself when it cannot be resolved. */
    private fun identityOf(parameter: Parameter, openAPI: OpenAPI): List<String?> =
        with(tryGetParametersFromRef(parameter, openAPI)) { listOf(`in`, name, `$ref`) }
}
