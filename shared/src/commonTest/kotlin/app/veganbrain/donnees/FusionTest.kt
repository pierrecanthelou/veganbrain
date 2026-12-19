package app.veganbrain.donnees

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cas de fusion communs au Worker et au téléphone (docs/cas-fusion.json, niveau C) : worker/test/fusion.test.ts
 * rejoue les mêmes. SYN-05, SYN-06, SYN-08 et bloc source de RCT-03.
 */
class FusionTest {
    @Test
    fun casCommuns() = runTest {
        val cas = Json.parseToJsonElement(CAS_FUSION).jsonObject.getValue("cas").jsonArray.map { it.jsonObject }
        assertTrue(cas.size >= 8, "cas lus : ${cas.size}")
        cas.forEach { c ->
            val depot = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler))
            var seq = 0L
            c.getValue("ecritures").jsonArray.map { it.jsonObject }.forEach { e ->
                val hlc = Hlc(
                    e.getValue("instant").jsonPrimitive.long,
                    e.getValue("compteur").jsonPrimitive.int,
                    e.getValue("appareil").jsonPrimitive.content,
                )
                val changements = e.getValue("champs").jsonObject.map { (champ, valeur) ->
                    Changement(++seq, c.getValue("entite").jsonPrimitive.content, "fiche-1", champ, valeur, hlc.toString())
                }
                depot.recevoir(changements, seq, heure = 0)
            }
            assertEquals(
                c.getValue("attendu"),
                JsonObject(depot.champs("fiche-1")),
                c.getValue("nom").jsonPrimitive.content,
            )
        }
    }
}
