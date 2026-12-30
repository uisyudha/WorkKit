package com.workkit.workbench.feature.health

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder

enum class HealthProviderTab(val label: String) {
    SATUSEHAT("SATUSEHAT"),
    BPJS("BPJS"),
    CUSTOM("Custom"),
}

enum class HealthSectionTab(val label: String) {
    PARAMS("Params"),
    HEADERS("Headers"),
    BODY("Body"),
    RESPONSE("Response"),
}

data class FhirPathVar(
    val key: String,
    val defaultValue: String = "",
    val description: String = "",
)

data class FhirQueryParam(
    val key: String,
    val defaultValue: String = "",
    val systemPrefix: String = "",
    val enabled: Boolean = true,
    val description: String = "",
)

data class FhirQueryRow(
    val id: String,
    val key: String,
    val value: String,
    val systemPrefix: String = "",
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
)

data class FhirOperation(
    val id: String,
    val resource: String,
    val subGroup: String = "",
    val name: String,
    val method: String,
    val pathTemplate: String,
    val isAuthEndpoint: Boolean = false,
    val isExampleOnly: Boolean = false,
    val pathVars: List<FhirPathVar> = emptyList(),
    val queryParams: List<FhirQueryParam> = emptyList(),
    val bodyTemplate: String = "",
    val templateVars: List<String> = emptyList(),
)

data class FhirResourceItem(
    val name: String,
    val endpointCount: Int,
)

data class FhirResourceGroup(
    val category: String,
    val items: List<FhirResourceItem>,
)

data class QuickBodyFieldDef(
    val path: String,
    val label: String,
    val inputType: String = "text", // text | select | date
    val options: List<String> = emptyList(),
)

data class QuickBodyField(
    val path: String,
    val label: String,
    val value: String,
    val inputType: String = "text",
    val options: List<String> = emptyList(),
)

data class BpjsSelectOption(
    val value: String,
    val label: String,
)

data class BpjsParamDef(
    val key: String,
    val label: String,
    val placeholder: String = "",
    val defaultValue: String = "",
    val required: Boolean = false,
    val kind: String = "text", // text | date | select
    val options: List<BpjsSelectOption> = emptyList(),
)

data class BpjsModuleDef(
    val id: String,
    val name: String,
    val shortDesc: String,
    val icon: String,
    val endpointCount: Int,
)

data class BpjsEndpointDef(
    val id: String,
    val moduleId: String,
    val group: String,
    val method: String,
    val title: String,
    val pathTemplate: String,
    val description: String = "",
    val contentType: String = "application/json; charset=utf-8",
    val params: List<BpjsParamDef> = emptyList(),
    val bodyTemplate: String = "",
    val bodyNotes: String = "",
)

data class BpjsCatalogData(
    val modules: List<BpjsModuleDef>,
    val endpoints: List<BpjsEndpointDef>,
)

object HealthCatalogHelper {

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val mustacheRegex = Regex("""\{\{([^}]+)\}\}""")
    private val arrayPartRegex = Regex("""^([^\[]+)\[(\d+)\]$""")
    private val braceParamRegex = Regex("""^\{([^}]+)\}$""")
    private val digitsRegex = Regex("""^\d+$""")

    val IDENTIFIER_PREFIX_OPTIONS: List<Pair<String, String>> = listOf(
        "NIK" to "https://fhir.kemkes.go.id/id/nik|",
        "NIK Ibu" to "https://fhir.kemkes.go.id/id/nik-ibu|",
        "Passport" to "https://fhir.kemkes.go.id/id/passport|",
        "IHS" to "https://fhir.kemkes.go.id/id/ihs-number|",
    )

    val SESSION_VAR_KEYS: List<Pair<String, String>> = listOf(
        "Org_id" to "Org_id (Organization ID)",
        "Patient_id" to "Patient_id (IHS Pasien)",
        "Practitioner_id" to "Practitioner_id (IHS Nakes)",
        "Location_id" to "Location_id (UUID Lokasi)",
        "Encounter_uuid" to "Encounter_uuid (UUID)",
        "Account_id" to "Account_id",
    )

    private val FHIR_GROUP_DEFINITIONS: List<Pair<String, List<String>>> = listOf(
        "Core & Identity" to listOf("Patient", "Practitioner", "Organization", "Location", "RelatedPerson"),
        "Clinical & Encounters" to listOf(
            "Encounter", "Condition", "Observation - TTV", "Composition", "Procedure",
            "AllergyIntolerance", "ClinicalImpression", "Immunization", "EpisodeOfCare",
            "CarePlan", "QuestionnaireResponse",
        ),
        "Medication & Diagnostics" to listOf(
            "Medication", "MedicationRequest", "MedicationDispense", "DiagnosticReport",
            "ImagingStudy", "ServiceRequest", "Specimen",
        ),
        "Billing & Coverage" to listOf(
            "Coverage", "CoverageEligibilityRequest", "CoverageEligibilityResponse",
            "Account", "ChargeItem", "Invoice", "Claim", "ClaimResponse",
            "PaymentReconciliation", "PaymentNotice",
        ),
        "Auth & Utilities" to listOf("O-Auth2", "Error Response"),
    )

    private val CANDIDATE_QUICK_PATHS: List<QuickBodyFieldDef> = listOf(
        QuickBodyFieldDef("id", "Resource ID"),
        QuickBodyFieldDef("identifier[0].value", "Identifier / NIK / Kode"),
        QuickBodyFieldDef("name[0].text", "Nama Lengkap"),
        QuickBodyFieldDef("name", "Nama Resource"),
        QuickBodyFieldDef("gender", "Gender", inputType = "select", options = listOf("female", "male")),
        QuickBodyFieldDef("birthDate", "Tanggal Lahir", inputType = "date"),
        QuickBodyFieldDef("status", "Status"),
        QuickBodyFieldDef("subject.reference", "Subject (Patient Ref)"),
        QuickBodyFieldDef("subject.display", "Nama Pasien"),
        QuickBodyFieldDef("patient.reference", "Patient Ref"),
        QuickBodyFieldDef("encounter.reference", "Encounter Ref"),
        QuickBodyFieldDef("participant[0].individual.reference", "Practitioner Ref"),
        QuickBodyFieldDef("participant[0].individual.display", "Nama Dokter / Nakes"),
        QuickBodyFieldDef("location[0].location.reference", "Location Ref"),
        QuickBodyFieldDef("serviceProvider.reference", "Organization Ref"),
        QuickBodyFieldDef("managingOrganization.reference", "Managing Organization"),
        QuickBodyFieldDef("period.start", "Waktu Mulai (ISO)"),
        QuickBodyFieldDef("period.end", "Waktu Selesai (ISO)"),
        QuickBodyFieldDef("effectiveDateTime", "Waktu Pengukuran (ISO)"),
        QuickBodyFieldDef("occurrenceDateTime", "Waktu Kejadian (ISO)"),
        QuickBodyFieldDef("code.coding[0].code", "Kode Klinis"),
        QuickBodyFieldDef("code.coding[0].display", "Nama Kode Klinis"),
        QuickBodyFieldDef("valueQuantity.value", "Nilai Ukur"),
        QuickBodyFieldDef("valueQuantity.unit", "Satuan"),
    )

    fun mapFhirSuggestedVar(resourceType: String): String? = when (resourceType) {
        "Patient" -> "Patient_id"
        "Practitioner" -> "Practitioner_id"
        "Organization" -> "Org_id"
        "Location" -> "Location_id"
        "Encounter" -> "Encounter_uuid"
        "Condition" -> "Condition_id"
        "Observation" -> "Observation_id"
        "AllergyIntolerance" -> "AllergyIntolerance_id"
        "DiagnosticReport" -> "DiagnosticReport_id"
        "CarePlan" -> "CarePlan_id"
        "ServiceRequest" -> "ServiceRequest_id"
        "Coverage" -> "Coverage_id"
        "CoverageEligibilityRequest" -> "CoverageEligibilityRequest_id"
        "Account" -> "Account_id"
        "Claim" -> "Claim_id"
        "ClaimResponse" -> "ClaimResponse_id"
        "Invoice" -> "Invoice_id"
        "PaymentReconciliation" -> "PaymentReconciliation_id"
        else -> null
    }

    fun groupSatuSehatResources(operations: List<FhirOperation>): List<FhirResourceGroup> {
        val counts = operations.groupingBy { it.resource }.eachCount()
        val seen = mutableSetOf<String>()
        val groups = mutableListOf<FhirResourceGroup>()

        for ((category, names) in FHIR_GROUP_DEFINITIONS) {
            val items = names.filter { (counts[it] ?: 0) > 0 }.map { res ->
                seen.add(res)
                FhirResourceItem(name = res, endpointCount = counts[res] ?: 0)
            }
            if (items.isNotEmpty()) {
                groups.add(FhirResourceGroup(category = category, items = items))
            }
        }

        val remaining = counts.keys.filter { it !in seen }.map { res ->
            FhirResourceItem(name = res, endpointCount = counts[res] ?: 0)
        }
        if (remaining.isNotEmpty()) {
            groups.add(FhirResourceGroup(category = "Other Resources", items = remaining))
        }
        return groups
    }

    fun resolveVariables(raw: String, vars: Map<String, String>): String {
        if (vars.isEmpty() || !raw.contains("{{")) return raw
        return mustacheRegex.replace(raw) { match ->
            val key = match.groupValues[1].trim()
            val value = vars[key]
            if (!value.isNullOrBlank()) value.trim() else match.value
        }
    }

    fun resolveSatuSehatPath(
        op: FhirOperation,
        pathVarValues: Map<String, String>,
        vars: Map<String, String>,
    ): String {
        if (op.isExampleOnly) return ""
        var path = op.pathTemplate
        for (pv in op.pathVars) {
            val rawVal = resolveVariables(pathVarValues[pv.key] ?: pv.defaultValue, vars).trim()
            val encoded = if (rawVal.isEmpty()) ":${pv.key}" else encodeSegment(rawVal)
            path = path.replace(":${pv.key}", encoded)
        }
        return resolveVariables(path, vars)
    }

    fun buildSatuSehatQueryString(
        rows: List<FhirQueryRow>,
        vars: Map<String, String>,
    ): String {
        val active = rows.filter { it.enabled && it.key.trim().isNotEmpty() }
        if (active.isEmpty()) return ""
        val pairs = active.map { row ->
            val fullValue = resolveVariables("${row.systemPrefix}${row.value}", vars)
            "${row.key.trim()}=$fullValue"
        }
        return "?${pairs.joinToString("&")}"
    }

    fun resolveVClaimPath(
        pathTemplate: String,
        paramValues: Map<String, String>,
    ): String {
        val parts = pathTemplate.split('/')
        val resolved = mutableListOf<String>()
        for (i in parts.indices) {
            val part = parts[i]
            val match = braceParamRegex.matchEntire(part)
            if (match == null) {
                resolved.add(part)
                continue
            }
            val key = match.groupValues[1]
            val value = (paramValues[key] ?: "").trim()
            val isLast = i == parts.lastIndex
            if (value.isEmpty() && isLast) {
                // Optional trailing filter parameter (e.g., Sep/updtglplg/list/.../{filter})
                continue
            }
            resolved.add(if (value.isEmpty()) "{$key}" else encodeSegment(value))
        }
        return resolved.joinToString("/")
    }

    fun buildBpjsBodyWithDefaults(
        bodyTemplate: String,
        moduleId: String,
        kodePpk: String,
        userWs: String,
    ): String {
        if (bodyTemplate.isBlank()) return ""
        val parsed = runCatching { prettyJson.parseToJsonElement(bodyTemplate) }.getOrNull()
            ?: return bodyTemplate
        val ppk = kodePpk.trim()
        val user = userWs.trim()
        val patched = patchBpjsJson(parsed, moduleId, ppk, user)
        return runCatching { prettyJson.encodeToString(JsonElement.serializer(), patched) }
            .getOrElse { bodyTemplate }
    }

    private fun patchBpjsJson(
        element: JsonElement,
        moduleId: String,
        ppk: String,
        user: String,
    ): JsonElement = when (element) {
        is JsonObject -> JsonObject(
            element.mapValues { (k, v) ->
                if (v is JsonPrimitive && v.isString) {
                    when {
                        ppk.isNotEmpty() && (k == "ppkPelayanan" || k == "ppkPelSep") -> JsonPrimitive(ppk)
                        user.isNotEmpty() && k == "user" -> {
                            if (moduleId == "prb" && !digitsRegex.matches(user)) v else JsonPrimitive(user)
                        }
                        else -> v
                    }
                } else {
                    patchBpjsJson(v, moduleId, ppk, user)
                }
            }
        )
        is JsonArray -> JsonArray(element.map { patchBpjsJson(it, moduleId, ppk, user) })
        else -> element
    }

    fun isValidJson(raw: String): Pair<Boolean, String?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false to "JSON body wajib diisi."
        return try {
            prettyJson.parseToJsonElement(trimmed)
            true to null
        } catch (err: Throwable) {
            false to (err.message ?: "Format JSON tidak valid")
        }
    }

    fun extractQuickBodyFields(bodyJson: String): List<QuickBodyField> {
        val trimmed = bodyJson.trim()
        if (!trimmed.startsWith("{")) return emptyList()
        val root = runCatching { prettyJson.parseToJsonElement(trimmed) }.getOrNull() ?: return emptyList()
        if (root !is JsonObject) return emptyList()

        return CANDIDATE_QUICK_PATHS.mapNotNull { def ->
            val elem = getAtJsonPath(root, def.path)
            if (elem is JsonPrimitive && !elem.content.isEmpty()) {
                QuickBodyField(
                    path = def.path,
                    label = def.label,
                    value = elem.content,
                    inputType = def.inputType,
                    options = def.options,
                )
            } else if (elem is JsonPrimitive && (elem.isString || elem.contentOrNull != null)) {
                QuickBodyField(
                    path = def.path,
                    label = def.label,
                    value = elem.contentOrNull.orEmpty(),
                    inputType = def.inputType,
                    options = def.options,
                )
            } else {
                null
            }
        }
    }

    fun updateJsonAtPath(bodyJson: String, path: String, newValue: String): String {
        val trimmed = bodyJson.trim()
        val root = runCatching { prettyJson.parseToJsonElement(trimmed) }.getOrNull() ?: return bodyJson
        val parts = path.split('.')
        val updated = setAtJsonPath(root, parts, 0, newValue)
        return runCatching { prettyJson.encodeToString(JsonElement.serializer(), updated) }
            .getOrElse { bodyJson }
    }

    private fun getAtJsonPath(root: JsonElement, path: String): JsonElement? {
        var cur: JsonElement? = root
        for (part in path.split('.')) {
            val obj = cur as? JsonObject ?: return null
            val arrMatch = arrayPartRegex.matchEntire(part)
            cur = if (arrMatch != null) {
                val arr = obj[arrMatch.groupValues[1]] as? JsonArray ?: return null
                val idx = arrMatch.groupValues[2].toIntOrNull() ?: return null
                arr.getOrNull(idx)
            } else {
                obj[part]
            }
        }
        return cur
    }

    private fun setAtJsonPath(
        current: JsonElement,
        parts: List<String>,
        depth: Int,
        newValue: String,
    ): JsonElement {
        if (depth >= parts.size) return JsonPrimitive(newValue)
        val obj = current as? JsonObject ?: return current
        val part = parts[depth]
        val arrMatch = arrayPartRegex.matchEntire(part)
        return if (arrMatch != null) {
            val key = arrMatch.groupValues[1]
            val idx = arrMatch.groupValues[2].toIntOrNull() ?: return current
            val arr = obj[key] as? JsonArray ?: return current
            if (idx !in arr.indices) return current
            val newArr = arr.toMutableList()
            newArr[idx] = if (depth == parts.lastIndex) {
                preservePrimitiveType(arr[idx], newValue)
            } else {
                setAtJsonPath(arr[idx], parts, depth + 1, newValue)
            }
            JsonObject(obj.toMutableMap().apply { put(key, JsonArray(newArr)) })
        } else {
            val child = obj[part] ?: return current
            val nextChild = if (depth == parts.lastIndex) {
                preservePrimitiveType(child, newValue)
            } else {
                setAtJsonPath(child, parts, depth + 1, newValue)
            }
            JsonObject(obj.toMutableMap().apply { put(part, nextChild) })
        }
    }

    private fun preservePrimitiveType(old: JsonElement, rawValue: String): JsonPrimitive {
        if (old is JsonPrimitive && !old.isString) {
            rawValue.toLongOrNull()?.let { return JsonPrimitive(it) }
            rawValue.toDoubleOrNull()?.let { return JsonPrimitive(it) }
        }
        return JsonPrimitive(rawValue)
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
