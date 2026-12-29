package com.workkit.workbench.feature.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthResponseParserTest {

    @Test
    fun prettyPrintJson_formatsCompactJson() {
        val raw = """{"a":1,"b":{"c":"ok"}}"""
        val pretty = HealthResponseParser.prettyPrintJson(raw)
        assertTrue(pretty.contains("\n"))
        assertTrue(pretty.contains("\"c\": \"ok\""))
    }

    @Test
    fun prettyPrintJson_returnsRawOnInvalidJson() {
        val raw = "plain text error"
        assertEquals(raw, HealthResponseParser.prettyPrintJson(raw))
    }

    @Test
    fun applyTemplateVariables_replacesAliasesAndLeavesUnmatched() {
        val path = "/Organization/{org_id}/Patient/{patientId}/sep/{kode_ppk}"
        val resolved = HealthResponseParser.applyTemplateVariables(
            pathTemplate = path,
            variables = mapOf("organizationId" to "10002837", "kodePpk" to "0123R001"),
        )
        assertEquals("/Organization/10002837/Patient/{patientId}/sep/0123R001", resolved)
    }

    @Test
    fun extractTemplateVariables_returnsUniqueOrderedPlaceholders() {
        val vars = HealthResponseParser.extractTemplateVariables("/a/{id}/b/{tglSEP}/c/{id}")
        assertEquals(listOf("id", "tglSEP"), vars)
    }

    @Test
    fun parseFhirSummary_handlesBundleWithPatient() {
        val json = """
            {
              "resourceType": "Bundle",
              "type": "searchset",
              "total": 1,
              "entry": [
                {
                  "resource": {
                    "resourceType": "Patient",
                    "id": "P001",
                    "gender": "male",
                    "birthDate": "1990-05-12",
                    "identifier": [{"system": "https://fhir.kemkes.go.id/id/nik", "value": "3171011205900001"}],
                    "name": [{"text": "Budi Santoso"}]
                  }
                }
              ]
            }
        """.trimIndent()

        val summary = HealthResponseParser.parseFhirSummary(json)
        assertNotNull(summary)
        assertTrue(summary!!.isBundle)
        assertEquals(1, summary.total)
        assertEquals(1, summary.records.size)
        assertEquals("Budi Santoso", summary.records[0].title)
        assertTrue(summary.records[0].fields.any { it.label == "Identifier" && it.value == "3171011205900001" })
    }

    @Test
    fun parseBpjsSummary_handlesPesertaPayload() {
        val json = """
            {
              "metaData": {"code": "200", "message": "OK"},
              "response": {
                "peserta": {
                  "nama": "SITI AMINAH",
                  "noKartu": "0001234567890",
                  "nik": "3201010101900002",
                  "sex": "P",
                  "tglLahir": "1990-01-01",
                  "statusPeserta": {"keterangan": "AKTIF"},
                  "hakKelas": {"keterangan": "KELAS I"},
                  "provUmum": {"kdProvider": "0123U001", "nmProvider": "KLINIK SEHAT"}
                }
              }
            }
        """.trimIndent()

        val summary = HealthResponseParser.parseBpjsSummary(json)
        assertNotNull(summary)
        assertEquals("200", summary!!.metaCode)
        assertEquals("Peserta", summary.payloadType)
        assertEquals("SITI AMINAH", summary.records[0].title)
        assertTrue(summary.records[0].fields.any { it.label == "Status" && it.value == "AKTIF" })
        assertTrue(summary.records[0].fields.any { it.label == "FKTP" && it.value == "0123U001 - KLINIK SEHAT" })
    }

    @Test
    fun parseFhirSummary_returnsNullForNonFhirJson() {
        assertNull(HealthResponseParser.parseFhirSummary("""{"hello":"world"}"""))
    }
}
