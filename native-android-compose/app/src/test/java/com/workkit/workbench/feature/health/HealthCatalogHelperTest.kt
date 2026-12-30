package com.workkit.workbench.feature.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthCatalogHelperTest {

    @Test
    fun resolveVariables_replacesKnownMustacheAndKeepsUnknown() {
        val result = HealthCatalogHelper.resolveVariables(
            "/Organization/{{Org_id}}/Patient/{{Patient_id}}/{{Unknown}}",
            mapOf("Org_id" to "10002837", "Patient_id" to "P001"),
        )
        assertEquals("/Organization/10002837/Patient/P001/{{Unknown}}", result)
    }

    @Test
    fun resolveSatuSehatPath_encodesAndResolvesPathVars() {
        val op = FhirOperation(
            id = "op-1",
            resource = "Patient",
            name = "Get by ID",
            method = "GET",
            pathTemplate = "/Patient/:id",
            pathVars = listOf(FhirPathVar(key = "id", defaultValue = "{{Patient_id}}")),
        )
        val path = HealthCatalogHelper.resolveSatuSehatPath(
            op = op,
            pathVarValues = mapOf("id" to "{{Patient_id}}"),
            vars = mapOf("Patient_id" to "P 001"),
        )
        assertEquals("/Patient/P%20001", path)
    }

    @Test
    fun buildSatuSehatQueryString_skipsDisabledAndPrefixesIdentifier() {
        val rows = listOf(
            FhirQueryRow("1", "identifier", "3171011205900001", systemPrefix = "https://fhir.kemkes.go.id/id/nik|", enabled = true),
            FhirQueryRow("2", "gender", "male", enabled = false),
            FhirQueryRow("3", "name", "Budi", enabled = true),
        )
        val qs = HealthCatalogHelper.buildSatuSehatQueryString(rows, emptyMap())
        assertEquals("?identifier=https://fhir.kemkes.go.id/id/nik|3171011205900001&name=Budi", qs)
    }

    @Test
    fun resolveVClaimPath_dropsOptionalTrailingEmptyParam() {
        val path = HealthCatalogHelper.resolveVClaimPath(
            "/Sep/updtglplg/list/bulan/{bulan}/tahun/{tahun}/{filter}",
            mapOf("bulan" to "05", "tahun" to "2026", "filter" to ""),
        )
        assertEquals("/Sep/updtglplg/list/bulan/05/tahun/2026", path)
    }

    @Test
    fun resolveVClaimPath_keepsUnfilledMiddlePlaceholderAndEncodesValues() {
        val path = HealthCatalogHelper.resolveVClaimPath(
            "/referensi/diagnosa/{keyword}",
            mapOf("keyword" to "A09 0"),
        )
        assertEquals("/referensi/diagnosa/A09%200", path)

        val missingMid = HealthCatalogHelper.resolveVClaimPath(
            "/Peserta/nokartu/{noKartu}/tglSEP/{tglSEP}",
            mapOf("noKartu" to "", "tglSEP" to "2026-05-01"),
        )
        assertEquals("/Peserta/nokartu/{noKartu}/tglSEP/2026-05-01", missingMid)
    }

    @Test
    fun buildBpjsBodyWithDefaults_patchesPpkAndGuardsNumericUserForPrb() {
        val template = """{"request":{"t_sep":{"ppkPelayanan":"OLD","user":"OLD_USER"}}}"""
        val sepResult = HealthCatalogHelper.buildBpjsBodyWithDefaults(
            bodyTemplate = template,
            moduleId = "sep",
            kodePpk = "0123R001",
            userWs = "Admin RS",
        )
        assertTrue(sepResult.contains("\"ppkPelayanan\": \"0123R001\""))
        assertTrue(sepResult.contains("\"user\": \"Admin RS\""))

        val prbResultNonNumeric = HealthCatalogHelper.buildBpjsBodyWithDefaults(
            bodyTemplate = template,
            moduleId = "prb",
            kodePpk = "0123R001",
            userWs = "Admin RS",
        )
        assertTrue(prbResultNonNumeric.contains("\"user\": \"OLD_USER\""))

        val prbResultNumeric = HealthCatalogHelper.buildBpjsBodyWithDefaults(
            bodyTemplate = template,
            moduleId = "prb",
            kodePpk = "0123R001",
            userWs = "12345",
        )
        assertTrue(prbResultNumeric.contains("\"user\": \"12345\""))
    }

    @Test
    fun extractAndUpdateQuickBodyFields_preservesNestedStructure() {
        val json = """{"resourceType":"Patient","name":[{"text":"Budi"}],"gender":"male","birthDate":"1990-01-01"}"""
        val fields = HealthCatalogHelper.extractQuickBodyFields(json)
        assertTrue(fields.any { it.path == "name[0].text" && it.value == "Budi" })
        assertTrue(fields.any { it.path == "gender" && it.inputType == "select" })
        assertTrue(fields.any { it.path == "birthDate" && it.inputType == "date" })

        val updated = HealthCatalogHelper.updateJsonAtPath(json, "name[0].text", "Siti Aminah")
        assertTrue(updated.contains("\"text\": \"Siti Aminah\""))
        assertTrue(updated.contains("\"gender\": \"male\""))
    }

    @Test
    fun isValidJson_validatesCorrectly() {
        assertTrue(HealthCatalogHelper.isValidJson("""{"ok":true}""").first)
        assertFalse(HealthCatalogHelper.isValidJson("").first)
        assertFalse(HealthCatalogHelper.isValidJson("{bad").first)
    }

    @Test
    fun groupSatuSehatResources_groupsKnownAndOtherResources() {
        val ops = listOf(
            FhirOperation("1", "Patient", name = "Search", method = "GET", pathTemplate = "/Patient"),
            FhirOperation("2", "Patient", name = "Create", method = "POST", pathTemplate = "/Patient"),
            FhirOperation("3", "Encounter", name = "Create", method = "POST", pathTemplate = "/Encounter"),
            FhirOperation("4", "CustomRes", name = "Read", method = "GET", pathTemplate = "/CustomRes"),
        )
        val groups = HealthCatalogHelper.groupSatuSehatResources(ops)
        assertTrue(groups.any { it.category == "Core & Identity" && it.items.any { i -> i.name == "Patient" && i.endpointCount == 2 } })
        assertTrue(groups.any { it.category == "Clinical & Encounters" && it.items.any { i -> i.name == "Encounter" && i.endpointCount == 1 } })
        assertTrue(groups.any { it.category == "Other Resources" && it.items.any { i -> i.name == "CustomRes" } })
    }

    @Test
    fun mapFhirSuggestedVar_mapsCommonTypes() {
        assertEquals("Patient_id", HealthCatalogHelper.mapFhirSuggestedVar("Patient"))
        assertEquals("Org_id", HealthCatalogHelper.mapFhirSuggestedVar("Organization"))
        assertEquals("Encounter_uuid", HealthCatalogHelper.mapFhirSuggestedVar("Encounter"))
        assertNull(HealthCatalogHelper.mapFhirSuggestedVar("UnknownResource"))
    }
}
