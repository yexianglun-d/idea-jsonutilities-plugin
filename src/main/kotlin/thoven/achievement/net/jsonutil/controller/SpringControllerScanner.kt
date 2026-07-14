package thoven.achievement.net.jsonutil.controller

import com.intellij.openapi.module.ModuleUtilCore
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.roots.TestSourcesFilter
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiAnnotationMemberValue
import com.intellij.psi.PsiArrayInitializerMemberValue
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiClassType
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiParameter
import com.intellij.psi.PsiReferenceExpression
import com.intellij.psi.PsiType
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.AnnotatedElementsSearch
import thoven.achievement.net.jsonutil.endpoint.RequestHeaderDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterDraft
import thoven.achievement.net.jsonutil.endpoint.RequestParameterLocation

/**
 * 将标准 Spring MVC/WebFlux 注解转换成与 PSI 生命周期无关的端点描述。
 */
object SpringControllerScanner {

    fun scan(project: Project): List<SpringControllerDescriptor> {
        val projectScope = GlobalSearchScope.projectScope(project)
        val classpathScope = GlobalSearchScope.allScope(project)
        val facade = JavaPsiFacade.getInstance(project)
        val classes = CONTROLLER_ANNOTATIONS
            .flatMap { annotationName ->
                // Spring annotations live in Maven/Gradle libraries, while candidates must stay in project sources.
                val annotationClass = facade.findClass(annotationName, classpathScope) ?: return@flatMap emptyList()
                AnnotatedElementsSearch.searchPsiClasses(annotationClass, projectScope).findAll()
            }
            .distinctBy { it.qualifiedName to it.containingFile?.virtualFile?.path }
            .filter { isProductionSource(project, it) }

        return classes.mapNotNull { parseController(project, it) }
            .sortedWith(compareBy({ it.reference.moduleName }, { it.reference.classQualifiedName }))
    }

    fun resolve(project: Project, reference: ControllerCollectionRef): Result<SpringControllerDescriptor> {
        return runCatching {
            scan(project).firstOrNull { it.reference.key == reference.key }
                ?: throw IllegalArgumentException("Controller 不存在: ${reference.classQualifiedName}")
        }
    }

    private fun parseController(project: Project, psiClass: PsiClass): SpringControllerDescriptor? {
        val qualifiedName = psiClass.qualifiedName ?: return null
        val sourceFile = psiClass.containingFile?.virtualFile ?: return null
        val moduleName = ModuleUtilCore.findModuleForPsiElement(psiClass)?.name ?: project.name
        val reference = ControllerCollectionRef(moduleName, qualifiedName, sourceFile.path)
        val classMapping = parseMapping(psiClass.getAnnotation(REQUEST_MAPPING), fixedMethod = null)
            ?: MappingInfo()

        val endpoints = psiClass.methods
            .filter { it.hasModifierProperty(PsiModifier.PUBLIC) }
            .flatMap { method -> parseMethod(reference, classMapping, method) }
            .sortedWith(compareBy({ it.path }, { it.httpMethod }, { it.methodName }))

        if (endpoints.isEmpty()) {
            return null
        }
        return SpringControllerDescriptor(reference, psiClass.name ?: qualifiedName, endpoints)
    }

    private fun parseMethod(
        controller: ControllerCollectionRef,
        classMapping: MappingInfo,
        method: PsiMethod
    ): List<SpringEndpointDescriptor> {
        val methodMapping = MAPPING_ANNOTATIONS.firstNotNullOfOrNull { (annotationName, fixedMethod) ->
            parseMapping(method.getAnnotation(annotationName), fixedMethod)
        } ?: return emptyList()
        val methods = methodMapping.methods.ifEmpty { listOf(ANY_METHOD) }
        val paths = classMapping.paths.ifEmpty { listOf("") }.flatMap { classPath ->
            methodMapping.paths.ifEmpty { listOf("") }.map { methodPath ->
                joinPaths(classPath, methodPath)
            }
        }
        val consumes = methodMapping.consumes.ifEmpty { classMapping.consumes }
        val produces = methodMapping.produces.ifEmpty { classMapping.produces }
        val template = createRequestTemplate(method, consumes, produces, classMapping.warnings + methodMapping.warnings)
        val methodKey = methodKey(method)

        return paths.flatMap { path ->
            methods.map { httpMethod ->
                SpringEndpointDescriptor(
                    methodName = method.name,
                    methodKey = methodKey,
                    mappingKey = "$httpMethod $path",
                    httpMethod = httpMethod,
                    path = path,
                    requestTemplate = template,
                    controller = controller
                )
            }
        }
    }

    private fun createRequestTemplate(
        method: PsiMethod,
        consumes: List<String>,
        produces: List<String>,
        mappingWarnings: List<String>
    ): SpringRequestTemplate {
        val parameters = mutableListOf<RequestParameterDraft>()
        val headers = mutableListOf<RequestHeaderDraft>()
        val warnings = mappingWarnings.toMutableList()
        var body: String? = null

        method.parameterList.parameters.forEach { parameter ->
            when {
                parameter.hasAnnotation(PATH_VARIABLE) -> parameters.add(
                    RequestParameterDraft(
                        RequestParameterLocation.PATH,
                        annotationName(parameter, PATH_VARIABLE),
                        JavaDtoSampleGenerator.sampleText(parameter.type)
                    )
                )
                parameter.hasAnnotation(REQUEST_PARAM) -> parameters.add(
                    RequestParameterDraft(
                        RequestParameterLocation.QUERY,
                        annotationName(parameter, REQUEST_PARAM),
                        annotationDefault(parameter, REQUEST_PARAM)
                            ?: JavaDtoSampleGenerator.sampleText(parameter.type)
                    )
                )
                parameter.hasAnnotation(REQUEST_HEADER) -> headers.add(
                    RequestHeaderDraft(
                        annotationName(parameter, REQUEST_HEADER),
                        annotationDefault(parameter, REQUEST_HEADER)
                            ?: JavaDtoSampleGenerator.sampleText(parameter.type)
                    )
                )
                parameter.hasAnnotation(REQUEST_BODY) -> {
                    if (body != null) {
                        warnings.add("检测到多个 RequestBody，仅保留最后一个")
                    }
                    val generated = JavaDtoSampleGenerator.generate(parameter.type)
                    body = generated.json
                    warnings.addAll(generated.warnings)
                }
                parameter.hasAnnotation(REQUEST_PART) || isMultipart(parameter.type) ->
                    warnings.add("参数 ${parameter.name} 使用 Multipart/RequestPart，需手工完善")
                parameter.hasAnnotation(MODEL_ATTRIBUTE) ->
                    warnings.add("参数 ${parameter.name} 使用 ModelAttribute，需手工完善")
                isServletContext(parameter.type) ->
                    warnings.add("参数 ${parameter.name} 是 Servlet 上下文对象，已跳过")
                isSimpleType(parameter.type) -> parameters.add(
                    RequestParameterDraft(
                        RequestParameterLocation.QUERY,
                        parameter.name,
                        JavaDtoSampleGenerator.sampleText(parameter.type)
                    )
                )
                else -> warnings.add("参数 ${parameter.name} 未标注，需手工完善")
            }
        }

        consumes.firstOrNull()?.let { putHeader(headers, "Content-Type", it) }
        if (body != null && consumes.isEmpty()) {
            putHeader(headers, "Content-Type", "application/json")
        }
        produces.firstOrNull()?.let { putHeader(headers, "Accept", it) }
        return SpringRequestTemplate(parameters, headers, body, warnings.distinct())
    }

    private fun parseMapping(annotation: PsiAnnotation?, fixedMethod: String?): MappingInfo? {
        annotation ?: return null
        val warnings = mutableListOf<String>()
        val paths = annotationStringValues(annotation, "path", warnings)
            .ifEmpty { annotationStringValues(annotation, "value", warnings) }
            .ifEmpty { listOf("") }
        val methods = fixedMethod?.let(::listOf)
            ?: annotationEnumValues(annotation, "method", warnings)
        return MappingInfo(
            paths = paths,
            methods = methods,
            consumes = annotationStringValues(annotation, "consumes", warnings),
            produces = annotationStringValues(annotation, "produces", warnings),
            warnings = warnings
        )
    }

    private fun annotationStringValues(
        annotation: PsiAnnotation,
        attribute: String,
        warnings: MutableList<String>
    ): List<String> {
        val value = annotation.findDeclaredAttributeValue(attribute) ?: return emptyList()
        return memberValues(value).mapNotNull { member ->
            val evaluated = JavaPsiFacade.getInstance(annotation.project)
                .constantEvaluationHelper
                .computeConstantExpression(member)
            (evaluated as? String) ?: run {
                warnings.add("注解 ${annotation.qualifiedName}.$attribute 无法解析，已忽略")
                null
            }
        }
    }

    private fun annotationEnumValues(
        annotation: PsiAnnotation,
        attribute: String,
        warnings: MutableList<String>
    ): List<String> {
        val value = annotation.findDeclaredAttributeValue(attribute) ?: return emptyList()
        return memberValues(value).mapNotNull { member ->
            (member as? PsiReferenceExpression)?.referenceName ?: run {
                warnings.add("注解 ${annotation.qualifiedName}.$attribute 无法解析，已忽略")
                null
            }
        }
    }

    private fun memberValues(value: PsiAnnotationMemberValue): List<PsiAnnotationMemberValue> {
        return if (value is PsiArrayInitializerMemberValue) value.initializers.toList() else listOf(value)
    }

    private fun annotationName(parameter: PsiParameter, annotationName: String): String {
        val annotation = parameter.getAnnotation(annotationName) ?: return parameter.name
        return listOf("name", "value")
            .firstNotNullOfOrNull { attribute ->
                (annotation.findDeclaredAttributeValue(attribute) as? PsiLiteralExpression)
                    ?.value
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
            }
            ?: parameter.name
    }

    private fun annotationDefault(parameter: PsiParameter, annotationName: String): String? {
        val value = parameter.getAnnotation(annotationName)
            ?.findDeclaredAttributeValue("defaultValue")
            ?: return null
        return (value as? PsiLiteralExpression)?.value?.toString()?.takeIf { it.isNotBlank() }
    }

    private fun putHeader(headers: MutableList<RequestHeaderDraft>, name: String, value: String) {
        val index = headers.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        val header = RequestHeaderDraft(name, value)
        if (index >= 0) headers[index] = header else headers.add(header)
    }

    private fun methodKey(method: PsiMethod): String {
        val parameters = method.parameterList.parameters.joinToString(",") { it.type.canonicalText }
        return "${method.name}($parameters)"
    }

    private fun joinPaths(classPath: String, methodPath: String): String {
        val segments = listOf(classPath, methodPath)
            .flatMap { it.split('/') }
            .filter { it.isNotBlank() }
        return if (segments.isEmpty()) "/" else "/" + segments.joinToString("/")
    }

    private fun isProductionSource(project: Project, psiClass: PsiClass): Boolean {
        val file = psiClass.containingFile?.virtualFile ?: return false
        val index = ProjectFileIndex.getInstance(project)
        return index.isInSource(file) &&
            !index.isInGeneratedSources(file) &&
            !TestSourcesFilter.isTestSources(file, project)
    }

    private fun isSimpleType(type: PsiType): Boolean {
        if (type is com.intellij.psi.PsiPrimitiveType) return true
        return type.canonicalText in SIMPLE_TYPES
    }

    private fun isMultipart(type: PsiType): Boolean {
        return type.canonicalText == "org.springframework.web.multipart.MultipartFile"
    }

    private fun isServletContext(type: PsiType): Boolean {
        return type.canonicalText.startsWith("jakarta.servlet.") ||
            type.canonicalText.startsWith("javax.servlet.")
    }

    private data class MappingInfo(
        val paths: List<String> = listOf(""),
        val methods: List<String> = emptyList(),
        val consumes: List<String> = emptyList(),
        val produces: List<String> = emptyList(),
        val warnings: List<String> = emptyList()
    )

    private const val ANY_METHOD = "ANY"
    private const val REQUEST_MAPPING = "org.springframework.web.bind.annotation.RequestMapping"
    private const val PATH_VARIABLE = "org.springframework.web.bind.annotation.PathVariable"
    private const val REQUEST_PARAM = "org.springframework.web.bind.annotation.RequestParam"
    private const val REQUEST_HEADER = "org.springframework.web.bind.annotation.RequestHeader"
    private const val REQUEST_BODY = "org.springframework.web.bind.annotation.RequestBody"
    private const val REQUEST_PART = "org.springframework.web.bind.annotation.RequestPart"
    private const val MODEL_ATTRIBUTE = "org.springframework.web.bind.annotation.ModelAttribute"
    private val CONTROLLER_ANNOTATIONS = listOf(
        "org.springframework.web.bind.annotation.RestController",
        "org.springframework.stereotype.Controller"
    )
    private val MAPPING_ANNOTATIONS = listOf(
        REQUEST_MAPPING to null,
        "org.springframework.web.bind.annotation.GetMapping" to "GET",
        "org.springframework.web.bind.annotation.PostMapping" to "POST",
        "org.springframework.web.bind.annotation.PutMapping" to "PUT",
        "org.springframework.web.bind.annotation.PatchMapping" to "PATCH",
        "org.springframework.web.bind.annotation.DeleteMapping" to "DELETE"
    )
    private val SIMPLE_TYPES = setOf(
        "java.lang.String", "java.lang.Boolean", "java.lang.Byte", "java.lang.Short",
        "java.lang.Integer", "java.lang.Long", "java.lang.Float", "java.lang.Double",
        "java.math.BigDecimal", "java.math.BigInteger", "java.util.UUID",
        "java.time.LocalDate", "java.time.LocalDateTime", "java.time.Instant"
    )
}
