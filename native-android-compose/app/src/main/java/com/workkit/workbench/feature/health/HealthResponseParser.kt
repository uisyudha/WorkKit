package com.workkit.workbench.feature.health

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class SummaryField(
    val label: String,
    val value: String,
)

data class SummaryRecord(
    val title: String,
    val subtitle: String? = null,
    val fields: List<SummaryField> = emptyList(),
    val resourceId: String? = null,
    val suggestedVarName: String? = null,
)

data class FhirSummary(
    val resourceType: String,
    val isBundle: Boolean,
    val total: Int?,
    val entryCount: Int,
    val headlineFields: List<SummaryField>,
    val records: List<SummaryRecord>,
)

data class BpjsSummary(
    val metaCode: String?,
    val metaMessage: String?,
    val payloadType: String,
    val listCount: Int?,
    val headlineFields: List<SummaryField>,
    val records: List<SummaryRecord>,
)

object HealthResponseParser {
    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val placeholderRegex = Regex("""\{([^}]+)\}""")

    fun prettyPrintJson(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val element = prettyJson.parseToJsonElement(trimmed)
            prettyJson.encodeToString(JsonElement.serializer(), element)
        }.getOrElse { trimmed }
    }

    fun extractTemplateVariables(pathTemplate: String): List<String> =
        placeholderRegex.findAll(pathTemplate)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()

    fun applyTemplateVariables(
        pathTemplate: String,
        variables: Map<String, String>,
    ): String {
        if (variables.isEmpty()) return pathTemplate
        val normalized = variables
            .filterValues { it.isNotBlank() }
            .mapKeys { normalizeVarKey(it.key) }

        return placeholderRegex.replace(pathTemplate) { match ->
            val rawKey = match.groupValues[1].trim()
            val canonical = canonicalVarKey(rawKey)
            val resolved = normalized[normalizeVarKey(rawKey)] ?: normalized[canonical]
            if (!resolved.isNullOrBlank()) resolved.trim() else match.value
        }
    }

    private fun normalizeVarKey(key: String): String =
        key.lowercase().replace("_", "").replace("-", "").replace(" ", "")

    private fun canonicalVarKey(key: String): String = when (normalizeVarKey(key)) {
        "orgid", "organizationid", "idorg" -> "organizationid"
        "kodeppk", "ppk", "kdppk", "ppkpelayanan" -> "kodeppk"
        "nokartu", "noka", "nomorkartu", "bpjsno" -> "nokartu"
        "nik", "nonik", "ktp" -> "nik"
        "tglsep", "tanggal", "tgl", "tglpelayanan" -> "tglsep"
        "nosep", "sep" -> "nosep"
        "norujukan", "rujukan" -> "norujukan"
        "patientid", "idpasien" -> "patientid"
        else -> normalizeVarKey(key)
    }

    fun parseFhirSummary(raw: String): FhirSummary? {
        val root = parseJsonObject(raw) ?: return null
        val resourceType = root.str("resourceType") ?: return null
        if (resourceType.equals("Bundle", ignoreCase = true)) {
            val entries = root["entry"] as? JsonArray ?: JsonArray(emptyList())
            val total = root.str("total")?.toIntOrNull()
            val records = entries.take(20).mapNotNull { entryElem ->
                val resource = (entryElem as? JsonObject)?.get("resource") as? JsonObject ?: return@mapNotNull null
                summarizeFhirResource(resource)
            }
            val headline = buildList {
                add(SummaryField("Tipe", "Bundle (${root.str("type") ?: "collection"})"))
                add(SummaryField("Entri", (total ?: entries.size).toString()))
                root.str("id")?.let { add(SummaryField("ID", it)) }
            }
            return FhirSummary(
                resourceType = "Bundle",
                isBundle = true,
                total = total ?: entries.size,
                entryCount = entries.size,
                headlineFields = headline,
                records = records,
            )
        }

        val single = summarizeFhirResource(root)
        val headline = buildList {
            add(SummaryField("Resource", resourceType))
            root.str("id")?.let { add(SummaryField("ID", it)) }
            root.str("status")?.let { add(SummaryField("Status", it)) }
        }
        return FhirSummary(
            resourceType = resourceType,
            isBundle = false,
            total = null,
            entryCount = 1,
            headlineFields = headline,
            records = listOf(single),
        )
    }

    private fun summarizeFhirResource(obj: JsonObject): SummaryRecord {
        val type = obj.str("resourceType") ?: "Resource"
        val id = obj.str("id")
        val fields = mutableListOf<SummaryField>()

        val displayName = extractFhirName(obj)
        val title = displayName ?: when (type) {
            "Encounter" -> obj.obj("class")?.str("display") ?: "Encounter"
            "Observation" -> extractCodeDisplay(obj["code"]) ?: "Observation"
            "Condition" -> extractCodeDisplay(obj["code"]) ?: "Condition"
            else -> "$type${if (id != null) " #$id" else ""}"
        }

        id?.let { fields.add(SummaryField("ID", it)) }
        obj.str("status")?.let { fields.add(SummaryField("Status", it)) }
        obj.str("gender")?.let { fields.add(SummaryField("Gender", it)) }
        obj.str("birthDate")?.let { fields.add(SummaryField("Tgl Lahir", it)) }
        extractFhirNik(obj)?.let { fields.add(SummaryField("Identifier", it)) }

        extractCodeDisplay(obj["code"])?.let {
            if (it != title) fields.add(SummaryField("Kode", it))
        }
        obj.obj("valueQuantity")?.let { q ->
            val v = q.str("value")
            val unit = q.str("unit") ?: q.str("code") ?: ""
            if (v != null) fields.add(SummaryField("Nilai", "$v $unit".trim()))
        }
        obj.str("valueString")?.let { fields.add(SummaryField("Nilai", it)) }

        obj.obj("subject")?.let { subj ->
            (subj.str("display") ?: subj.str("reference"))?.let {
                fields.add(SummaryField("Subjek", it))
            }
        }
        obj.obj("period")?.let { p ->
            val start = p.str("start")
            val end = p.str("end")
            if (start != null || end != null) {
                fields.add(SummaryField("Periode", listOfNotNull(start, end).joinToString(" → ")))
            }
        }
        obj.str("effectiveDateTime")?.let { fields.add(SummaryField("Waktu", it)) }
        obj.str("onsetDateTime")?.let { fields.add(SummaryField("Onset", it)) }
        obj.str("active")?.let { fields.add(SummaryField("Aktif", if (it == "true") "Ya" else "Tidak")) }
        obj.obj("clinicalStatus")?.let { cs ->
            extractCodeDisplay(cs)?.let { fields.add(SummaryField("Klinis", it)) }
        }

        if (fields.size <= 1) {
            obj.entries
                .filter { (k, v) -> k != "resourceType" && k != "meta" && v is JsonPrimitive }
                .take(6)
                .forEach { (k, v) ->
                    v.jsonPrimitive.contentOrNull?.let { fields.add(SummaryField(k, it)) }
                }
        }

        return SummaryRecord(
            title = title,
            subtitle = type,
            fields = fields.take(10),
            resourceId = id,
            suggestedVarName = if (id != null) HealthCatalogHelper.mapFhirSuggestedVar(type) else null,
        )
    }

    private fun extractFhirName(obj: JsonObject): String? {
        obj.str("name")?.let { return it }
        val names = obj["name"] as? JsonArray ?: return null
        val first = names.firstOrNull() as? JsonObject ?: return null
        first.str("text")?.let { return it }
        val given = (first["given"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.joinToString(" ")
            .orEmpty()
        val family = first.str("family").orEmpty()
        return listOf(given, family).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }
    }

    private fun extractFhirNik(obj: JsonObject): String? {
        val ids = obj["identifier"] as? JsonArray ?: return null
        val preferred = ids.firstOrNull { elem ->
            val sys = (elem as? JsonObject)?.str("system").orEmpty()
            sys.contains("nik", ignoreCase = true) || sys.contains("ihs", ignoreCase = true)
        } as? JsonObject ?: ids.firstOrNull() as? JsonObject ?: return null
        return preferred.str("value")
    }

    private fun extractCodeDisplay(element: JsonElement?): String? {
        val obj = element as? JsonObject ?: return null
        obj.str("text")?.let { return it }
        val coding = (obj["coding"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val display = coding.str("display")
        val code = coding.str("code")
        return when {
            !display.isNullOrBlank() && !code.isNullOrBlank() -> "$display ($code)"
            !display.isNullOrBlank() -> display
            !code.isNullOrBlank() -> code
            else -> null
        }
    }

    fun parseBpjsSummary(raw: String): BpjsSummary? {
        val root = parseJsonObject(raw) ?: return null
        val meta = root.obj("metaData") ?: root.obj("metadata")
        val metaCode = meta?.str("code")
        val metaMessage = meta?.str("message")

        val responseElement = root["response"]
        val payloadObj = when (responseElement) {
            is JsonObject -> responseElement
            null -> root.takeIf { meta == null }
            else -> null
        }

        val headline = buildList {
            if (metaCode != null) add(SummaryField("Kode", metaCode))
            if (metaMessage != null) add(SummaryField("Pesan", metaMessage))
        }

        val records = mutableListOf<SummaryRecord>()
        var payloadType = "Respons"
        var listCount: Int? = null

        when {
            payloadObj?.obj("peserta") != null -> {
                val p = payloadObj.obj("peserta")!!
                payloadType = "Peserta"
                records.add(summarizeBpjsPeserta(p))
            }
            payloadObj?.obj("sep") != null -> {
                val s = payloadObj.obj("sep")!!
                payloadType = "SEP"
                records.add(summarizeGenericObject(s, "Data SEP"))
            }
            payloadObj?.obj("rujukan") != null -> {
                val r = payloadObj.obj("rujukan")!!
                payloadType = "Rujukan"
                records.add(summarizeBpjsRujukan(r))
            }
            payloadObj != null -> {
                val listEntry = listOf("list", "poli", "diagnosa", "faskes", "tindakan", "sep", "rujukan", "histori")
                    .firstNotNullOfOrNull { key ->
                        val arr = payloadObj[key] as? JsonArray
                        if (arr != null) key to arr else null
                    }
                if (listEntry != null) {
                    val (key, arr) = listEntry
                    payloadType = "Daftar ${key.replaceFirstChar { it.uppercase() }}"
                    listCount = arr.size
                    arr.take(25).forEachIndexed { idx, elem ->
                        val itemObj = elem as? JsonObject
                        if (itemObj != null) {
                            records.add(summarizeGenericObject(itemObj, "${key.replaceFirstChar { it.uppercase() }} #${idx + 1}"))
                        }
                    }
                } else if (payloadObj.str("noSep") != null) {
                    payloadType = "SEP"
                    records.add(summarizeGenericObject(payloadObj, payloadObj.str("noSep") ?: "Data SEP"))
                } else if (payloadObj.str("noKartu") != null) {
                    payloadType = "Peserta"
                    records.add(summarizeBpjsPeserta(payloadObj))
                } else if (payloadObj.isNotEmpty()) {
                    payloadType = "Data"
                    records.add(summarizeGenericObject(payloadObj, "Detail Respons"))
                }
            }
            responseElement is JsonPrimitive && responseElement.isString -> {
                payloadType = "Terenkripsi / Teks"
                records.add(
                    SummaryRecord(
                        title = "Payload String",
                        fields = listOf(SummaryField("Isi", responseElement.content.take(240))),
                    ),
                )
            }
            responseElement is JsonArray -> {
                payloadType = "Daftar"
                listCount = responseElement.size
                responseElement.take(25).forEachIndexed { idx, elem ->
                    val itemObj = elem as? JsonObject
                    if (itemObj != null) {
                        records.add(summarizeGenericObject(itemObj, "Item #${idx + 1}"))
                    }
                }
            }
        }

        if (meta == null && records.isEmpty()) return null

        return BpjsSummary(
            metaCode = metaCode,
            metaMessage = metaMessage,
            payloadType = payloadType,
            listCount = listCount,
            headlineFields = headline,
            records = records,
        )
    }

    private fun summarizeBpjsPeserta(p: JsonObject): SummaryRecord {
        val fields = buildList {
            p.str("noKartu")?.let { add(SummaryField("No. Kartu", it)) }
            p.str("nik")?.let { add(SummaryField("NIK", it)) }
            p.str("sex")?.let { add(SummaryField("Gender", if (it == "L") "Laki-laki" else if (it == "P") "Perempuan" else it)) }
            p.str("tglLahir")?.let { add(SummaryField("Tgl Lahir", it)) }
            p.obj("statusPeserta")?.str("keterangan")?.let { add(SummaryField("Status", it)) }
            p.obj("hakKelas")?.str("keterangan")?.let { add(SummaryField("Hak Kelas", it)) }
            p.obj("jenisPeserta")?.str("keterangan")?.let { add(SummaryField("Jenis", it)) }
            p.obj("provUmum")?.let { f ->
                val text = listOfNotNull(f.str("kdProvider"), f.str("nmProvider")).joinToString(" - ")
                if (text.isNotBlank()) add(SummaryField("FKTP", text))
            }
            p.obj("mr")?.str("noMR")?.let { add(SummaryField("No. MR", it)) }
        }
        return SummaryRecord(
            title = p.str("nama") ?: p.str("noKartu") ?: "Peserta BPJS",
            subtitle = p.obj("statusPeserta")?.str("keterangan") ?: "Peserta",
            fields = fields,
        )
    }

    private fun summarizeBpjsRujukan(r: JsonObject): SummaryRecord {
        val fields = buildList {
            r.str("noKunjungan")?.let { add(SummaryField("No. Rujukan", it)) }
            r.str("tglKunjungan")?.let { add(SummaryField("Tgl Rujukan", it)) }
            r.obj("peserta")?.str("nama")?.let { add(SummaryField("Peserta", it)) }
            r.obj("peserta")?.str("noKartu")?.let { add(SummaryField("No. Kartu", it)) }
            r.obj("poliRujukan")?.str("nama")?.let { add(SummaryField("Poli", it)) }
            r.obj("diagnosa")?.let { d ->
                val txt = listOfNotNull(d.str("kode"), d.str("nama")).joinToString(" - ")
                if (txt.isNotBlank()) add(SummaryField("Diagnosa", txt))
            }
            r.obj("provPerujuk")?.str("nama")?.let { add(SummaryField("Perujuk", it)) }
            r.str("keluhan")?.takeIf { it.isNotBlank() }?.let { add(SummaryField("Keluhan", it)) }
        }
        return SummaryRecord(
            title = r.str("noKunjungan") ?: "Rujukan BPJS",
            subtitle = r.obj("pelayanan")?.str("nama") ?: "Rujukan",
            fields = fields,
        )
    }

    private fun summarizeGenericObject(obj: JsonObject, fallbackTitle: String): SummaryRecord {
        val title = obj.str("nama")
            ?: obj.str("nmProvider")
            ?: obj.str("noSep")
            ?: obj.str("noRujukan")
            ?: obj.str("noKunjungan")
            ?: obj.str("kode")
            ?: fallbackTitle
        val fields = mutableListOf<SummaryField>()
        obj.entries.forEach { (k, v) ->
            when (v) {
                is JsonPrimitive -> v.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                    fields.add(SummaryField(k, it))
                }
                is JsonObject -> {
                    val nested = v.str("keterangan") ?: v.str("nama") ?: v.str("nmProvider") ?: v.str("kode")
                    if (!nested.isNullOrBlank()) fields.add(SummaryField(k, nested))
                }
                is JsonArray -> fields.add(SummaryField(k, "${v.size} item"))
            }
        }
        return SummaryRecord(
            title = title,
            subtitle = obj.str("tglSep") ?: obj.str("tglKunjungan") ?: obj.str("kode"),
            fields = fields.take(10),
        )
    }

    private fun parseJsonObject(raw: String): JsonObject? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            prettyJson.parseToJsonElement(trimmed).jsonObject
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.obj(key: String): JsonObject? =
        this[key] as? JsonObject
}
