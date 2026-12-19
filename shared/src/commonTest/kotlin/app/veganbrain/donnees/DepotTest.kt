package app.veganbrain.donnees

import app.cash.sqldelight.db.SqlDriver
import app.veganbrain.domaine.Entite
import app.veganbrain.domaine.Note
import app.veganbrain.domaine.Source
import app.veganbrain.domaine.TypeSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DepotTest {
    private var horloge = 1_797_148_800_000L
    private val pilote: SqlDriver = piloteDeTest()

    private fun TestScope.depot() = Depot(pilote, StandardTestDispatcher(testScheduler), maintenant = { horloge })

    private val tofu = mapOf("nom" to JsonPrimitive("Tofu fumé"), "note" to JsonPrimitive("bon"))

    /** SYN-01 : identifiant créé sur le téléphone, fiche visible tout de suite (part de FPR-08). */
    @Test
    fun uneCreationEstVisibleToutDeSuite() = runTest {
        val depot = depot()
        val id = depot.creer(Entite.Produit, tofu)
        assertTrue(Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}").matches(id), id)
        val produit = depot.produits.first().single()
        assertEquals(id, produit.id)
        assertEquals("Tofu fumé", produit.nom)
        assertEquals(Note.Bon, produit.note)
        assertTrue(depot.etatSynchro.first().enAttente)
    }

    @Test
    fun uneRecetteSeRelitTelleQuelle() = runTest {
        val depot = depot()
        val source = Source(TypeSource.Livre, page = "84")
        depot.creer(
            Entite.Recette,
            mapOf(
                "nom" to JsonPrimitive("Chili sin carne"),
                "source" to source.enJson(),
                "note" to JsonPrimitive("super"),
                "ajustements" to JsonPrimitive("Seitan Les Prés Verts à la place du bœuf."),
            ),
        )
        val recette = depot.recettes.first().single()
        assertEquals(source, recette.source)
        assertEquals("Seitan Les Prés Verts à la place du bœuf.", recette.ajustements)
        assertTrue(depot.produits.first().isEmpty())
    }

    /** SYN-02 : la modification et sa ligne d'outbox, ensemble ou pas du tout. */
    @Test
    fun siLaFileRefuseLaModificationNEstPasAppliquee() = runTest {
        val depot = depot()
        val id = depot.creer(Entite.Produit, tofu)
        val avant = depot.champs(id)
        pilote.execute(
            null,
            "CREATE TRIGGER panne BEFORE INSERT ON outbox BEGIN SELECT RAISE(ABORT, 'panne simulee'); END",
            0,
        ).value

        assertFailsWith<Exception> { depot.modifier(id, mapOf("note" to JsonPrimitive("super"))) }
        assertFailsWith<Exception> { depot.supprimer(id) }
        assertFailsWith<Exception> { depot.creer(Entite.Produit, tofu) }

        assertEquals(avant, depot.champs(id), "SYN-02")
        assertEquals(1, depot.produits.first().size, "SYN-02")
        assertEquals(1, depot.lot().size, "SYN-02")
    }

    /** FPR-08 : seuls les champs donnés partent ; SYN-03 : dans l'ordre d'écriture. */
    @Test
    fun laFileGardeLOrdreEtLesSeulsChampsModifies() = runTest {
        val depot = depot()
        val id = depot.creer(Entite.Produit, tofu)
        depot.modifier(id, mapOf("note" to JsonNull))
        depot.supprimer(id)
        val lot = depot.lot()
        assertEquals(
            listOf(
                JsonObject(tofu + ("creation" to JsonPrimitive(true))),
                JsonObject(mapOf("note" to JsonNull)),
                JsonObject(mapOf("supprimee" to JsonPrimitive(true))),
            ),
            lot.map { it.champs },
        )
        assertEquals(lot.map { it.hlc }.sorted(), lot.map { it.hlc })
        assertEquals(3, lot.map { it.id }.toSet().size)
    }

    /** SUP-05 : la fiche sort de la liste ; SYN-08 : elle n'y revient pas. */
    @Test
    fun uneFicheSupprimeeNeRevientPas() = runTest {
        val depot = depot()
        val id = depot.creer(Entite.Produit, tofu)
        depot.supprimer(id)
        assertTrue(depot.produits.first().isEmpty())
        assertEquals(setOf("supprimee"), depot.champs(id).keys)
        depot.modifier(id, mapOf("note" to JsonPrimitive("super")))
        assertEquals(setOf("supprimee"), depot.champs(id).keys)
        assertEquals(2, depot.lot().size, "rien à envoyer pour une fiche supprimée")
    }

    /** SYN-07, sur la base : l'HLC suit la dernière posée ou reçue, même après un redémarrage. */
    @Test
    fun lHlcNeReculePasApresUnRedemarrage() = runTest {
        val id = depot().creer(Entite.Produit, tofu)
        horloge -= 3_600_000
        val depot = depot()
        depot.modifier(id, mapOf("note" to JsonPrimitive("super")))
        assertEquals(Note.Extra, depot.produits.first().single().note)

        val recue = Hlc(horloge + 7_200_000, 3, "autre")
        depot.recevoir(listOf(Changement(1, "produit", id, "note", JsonPrimitive("pas_bon"), recue.toString())), 1, horloge)
        assertEquals(Note.PasBon, depot.produits.first().single().note)
        depot.modifier(id, mapOf("note" to JsonPrimitive("bon")))
        assertEquals(Note.Bon, depot.produits.first().single().note)
    }

    /** SYN-05 : l'écart au serveur corrige les HLC posées ensuite, pas les anciennes. */
    @Test
    fun lEcartAuServeurCorrigeLHorloge() = runTest {
        val depot = depot()
        depot.recevoir(emptyList(), 0, heure = horloge + 500)
        depot.creer(Entite.Produit, tofu)
        assertEquals(horloge + 500, Hlc.lire(depot.lot().single().hlc)?.instant)
    }

    /** LIS-06 : l'ordre vient de l'HLC de création, que rien ne change ensuite. */
    @Test
    fun laDateDeCreationNeChangePlus() = runTest {
        val depot = depot()
        val id = depot.creer(Entite.Produit, tofu)
        val creation = depot.produits.first().single().creation
        horloge += 1000
        depot.modifier(id, mapOf("note" to JsonPrimitive("super")))
        val tardive = Hlc(horloge + 9000, 0, "autre").toString()
        depot.recevoir(listOf(Changement(1, "produit", id, "creation", JsonPrimitive(true), tardive)), 1, horloge)
        assertEquals(creation, depot.produits.first().single().creation)
    }

    @Test
    fun deuxTelephonesNOntPasLeMemeIdentifiant() = runTest {
        val un = depot().also { it.creer(Entite.Produit, tofu) }.lot().single().hlc
        val autre = Depot(piloteDeTest(), StandardTestDispatcher(testScheduler), maintenant = { horloge })
        autre.creer(Entite.Produit, tofu)
        assertNotEquals(un, autre.lot().single().hlc)
        assertFalse(un.substring(22).isEmpty())
    }
}
