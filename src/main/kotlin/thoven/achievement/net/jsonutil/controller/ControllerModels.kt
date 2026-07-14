package thoven.achievement.net.jsonutil.controller

import thoven.achievement.net.jsonutil.endpoint.EndpointSourceKind
import thoven.achievement.net.jsonutil.endpoint.EndpointSourceSnapshot
import thoven.achievement.net.jsonutil.endpoint.RequestDraft
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterDraft

data class ControllerCollectionRef(
    val moduleName: String,
    val classQualifiedName: String,
    val sourceFilePath: String
) {
    val key: String get() = "$moduleName:$classQualifiedName"
}

data class SpringRequestTemplate(
    val parameters: List<RequestParameterDraft> = emptyList(),
    val headers: List<RequestHeaderDraft> = emptyList(),
    val body: String? = null,
    val warnings: List<String> = emptyList()
)

data class SpringEndpointDescriptor(
    val methodName: String,
    val methodKey: String,
    val mappingKey: String,
    val httpMethod: String,
    val path: String,
    val requestTemplate: SpringRequestTemplate,
    val controller: ControllerCollectionRef
) {
    val displayName: String get() = "$httpMethod $path · $methodName"

    fun toDraft(baseUrl: String, defaultHeaders: List<RequestHeaderDraft>): RequestDraft {
        val mergedHeaders = mergeHeaders(requestTemplate.headers, defaultHeaders)
        return RequestDraft(
            method = httpMethod,
            url = joinBaseUrlAndPath(baseUrl, path),
            parameters = requestTemplate.parameters,
            headers = mergedHeaders,
            body = requestTemplate.body,
            source = EndpointSourceSnapshot(
                kind = EndpointSourceKind.SPRING_CONTROLLER,
                sourceFilePath = controller.sourceFilePath,
                moduleName = controller.moduleName,
                controllerClassName = controller.classQualifiedName,
                controllerMethodKey = methodKey,
                controllerMappingKey = mappingKey
            ),
            warnings = requestTemplate.warnings
        )
    }

    private fun mergeHeaders(
        generated: List<RequestHeaderDraft>,
        defaults: List<RequestHeaderDraft>
    ): List<RequestHeaderDraft> {
        val merged = generated.toMutableList()
        defaults.forEach { header ->
            val existingIndex = merged.indexOfFirst { it.name.equals(header.name, ignoreCase = true) }
            if (existingIndex >= 0) {
                merged[existingIndex] = header
            } else {
                merged.add(header)
            }
        }
        return merged
    }

    private fun joinBaseUrlAndPath(baseUrl: String, path: String): String {
        val base = baseUrl.trim().trimEnd('/')
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        return if (base.isEmpty()) normalizedPath else base + normalizedPath
    }
}

data class SpringControllerDescriptor(
    val reference: ControllerCollectionRef,
    val displayName: String,
    val endpoints: List<SpringEndpointDescriptor>
)
