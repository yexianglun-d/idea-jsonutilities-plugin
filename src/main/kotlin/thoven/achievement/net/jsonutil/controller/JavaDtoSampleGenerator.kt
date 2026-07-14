package thoven.achievement.net.jsonutil.controller

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.intellij.psi.PsiArrayType
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiClassType
import com.intellij.psi.PsiEnumConstant
import com.intellij.psi.PsiField
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiModifierListOwner
import com.intellij.psi.PsiPrimitiveType
import com.intellij.psi.PsiType

data class DtoSampleResult(
    val json: String,
    val warnings: List<String>
)

/**
 * 只读取 Java PSI 生成示例 JSON，不实例化项目类，也不执行用户代码。
 */
internal object JavaDtoSampleGenerator {

    fun generate(type: PsiType): DtoSampleResult {
        val warnings = linkedSetOf<String>()
        val element = generateElement(type, depth = 0, visiting = linkedSetOf(), warnings)
        return DtoSampleResult(element.toString(), warnings.toList())
    }

    fun sampleText(type: PsiType): String {
        val element = generateElement(type, depth = 0, visiting = linkedSetOf(), linkedSetOf())
        return when {
            element.isJsonPrimitive && element.asJsonPrimitive.isString -> element.asString
            else -> element.toString()
        }
    }

    private fun generateElement(
        type: PsiType,
        depth: Int,
        visiting: MutableSet<String>,
        warnings: MutableSet<String>
    ): JsonElement {
        primitiveValue(type)?.let { return it }
        if (type is PsiArrayType) {
            return JsonArray().apply {
                add(generateElement(type.componentType, depth + 1, visiting, warnings))
            }
        }
        if (type !is PsiClassType) {
            warnings.add("无法解析类型 ${type.canonicalText}，已使用 null")
            return JsonNull.INSTANCE
        }

        val canonical = type.rawType().canonicalText
        knownClassValue(canonical)?.let { return it }
        val resolved = type.resolve()
        if (resolved == null) {
            warnings.add("无法解析类型 $canonical，已使用 null")
            return JsonNull.INSTANCE
        }
        if (isCollection(resolved)) {
            val itemType = type.parameters.firstOrNull() ?: PsiType.getJavaLangString(resolved.manager, resolved.resolveScope)
            return JsonArray().apply { add(generateElement(itemType, depth + 1, visiting, warnings)) }
        }
        if (isMap(resolved)) {
            return JsonObject()
        }
        if (canonical == "java.util.Optional") {
            val valueType = type.parameters.firstOrNull() ?: return JsonNull.INSTANCE
            return generateElement(valueType, depth, visiting, warnings)
        }
        if (resolved.isEnum) {
            val first = resolved.fields.filterIsInstance<PsiEnumConstant>().firstOrNull()?.name ?: "VALUE"
            return JsonPrimitive(first)
        }

        val identity = resolved.qualifiedName ?: resolved.name ?: canonical
        if (identity in visiting) {
            warnings.add("检测到循环引用 $identity，已使用 null")
            return JsonNull.INSTANCE
        }
        if (depth >= MAX_DEPTH) {
            warnings.add("DTO ${resolved.name} 超过 $MAX_DEPTH 层，已使用 null")
            return JsonNull.INSTANCE
        }

        visiting.add(identity)
        val result = JsonObject()
        propertiesOf(resolved).forEach { property ->
            if (property.annotationOwner.hasAnnotation(JSON_IGNORE)) {
                return@forEach
            }
            val jsonName = property.annotationOwner.getAnnotation(JSON_PROPERTY)
                ?.findDeclaredAttributeValue("value")
                ?.let { annotationValue ->
                    (annotationValue as? com.intellij.psi.PsiLiteralExpression)?.value as? String
                }
                ?.takeIf { it.isNotBlank() }
                ?: property.name
            result.add(jsonName, generateElement(property.type, depth + 1, visiting, warnings))
        }
        visiting.remove(identity)
        return result
    }

    private fun propertiesOf(psiClass: PsiClass): List<DtoProperty> {
        if (psiClass.isRecord) {
            return psiClass.recordComponents.map { component ->
                DtoProperty(component.name, component.type, component)
            }
        }
        return psiClass.fields.mapNotNull { field ->
            if (field.hasModifierProperty(PsiModifier.STATIC) ||
                field.hasModifierProperty(PsiModifier.TRANSIENT)
            ) {
                null
            } else {
                DtoProperty(field.name, field.type, field)
            }
        }
    }

    private fun primitiveValue(type: PsiType): JsonElement? {
        if (type !is PsiPrimitiveType) {
            return null
        }
        return when (type.canonicalText) {
            "boolean" -> JsonPrimitive(true)
            "char" -> JsonPrimitive("a")
            else -> JsonPrimitive(1)
        }
    }

    private fun knownClassValue(canonical: String): JsonElement? {
        return when (canonical) {
            "java.lang.String", "java.lang.Character", "char" -> JsonPrimitive("string")
            "java.lang.Boolean" -> JsonPrimitive(true)
            "java.lang.Byte", "java.lang.Short", "java.lang.Integer", "java.lang.Long",
            "java.lang.Float", "java.lang.Double", "java.math.BigDecimal", "java.math.BigInteger" -> JsonPrimitive(1)
            "java.util.UUID" -> JsonPrimitive("00000000-0000-0000-0000-000000000001")
            "java.time.LocalDate" -> JsonPrimitive("2026-01-01")
            "java.time.LocalDateTime", "java.time.OffsetDateTime", "java.time.ZonedDateTime",
            "java.time.Instant", "java.util.Date" -> JsonPrimitive("2026-01-01T00:00:00Z")
            else -> null
        }
    }

    private fun isCollection(psiClass: PsiClass): Boolean {
        return psiClass.qualifiedName in COLLECTION_TYPES || psiClass.supers.any(::isCollection)
    }

    private fun isMap(psiClass: PsiClass): Boolean {
        return psiClass.qualifiedName in MAP_TYPES || psiClass.supers.any(::isMap)
    }

    private const val MAX_DEPTH = 3
    private const val JSON_PROPERTY = "com.fasterxml.jackson.annotation.JsonProperty"
    private const val JSON_IGNORE = "com.fasterxml.jackson.annotation.JsonIgnore"
    private data class DtoProperty(
        val name: String,
        val type: PsiType,
        val annotationOwner: PsiModifierListOwner
    )
    private val COLLECTION_TYPES = setOf(
        "java.lang.Iterable",
        "java.util.Collection",
        "java.util.List",
        "java.util.Set"
    )
    private val MAP_TYPES = setOf("java.util.Map")
}
