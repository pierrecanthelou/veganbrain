package app.veganbrain.donnees

import app.veganbrain.domaine.Entite
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Client de la synchro contre un faux serveur : SYN-04, SYN-11 (ordre, écho) et ERR-03, part de la tranche 1. */
class SynchroTest {
    private class Requete(val chemin: String, val requete: String, val jeton: String?, val corps: String)

    private val pilote = piloteDeTest()
    private val recues = mutableListOf<Requete>()
    private lateinit var photos: Photos
    private var acces: Acces? = Acces("https://api.veganbrain.invalid", "jeton-de-test", "carnet-1")

    private fun ids(corps: String) =
        Json.parseToJsonElement(corps).jsonObject.getValue("mutations").jsonArray
            .map { it.jsonObject.getValue("id").jsonPrimitive.content }

    private fun MockRequestHandleScope.accuser(corps: String) =
        respond("""{"acceptees":[${ids(corps).joinToString { "\"$it\"" }}],"heure":0}""")

    private fun MockRequestHandleScope.pageVide() = respond("""{"changements":[],"curseur":0,"reste":false,"heure":0}""")

    private fun TestScope.monter(
        version: String = "1",
        repondre: suspend MockRequestHandleScope.(chemin: String, corps: String, data: HttpRequestData) -> HttpResponseData,
    ): Pair<Depot, Synchro> {
        val depot = Depot(pilote, StandardTestDispatcher(testScheduler))
        val moteur = MockEngine { requete ->
            val corps = requete.body.toByteArray().decodeToString()
            recues += Requete(requete.url.encodedPath, requete.url.encodedQuery, requete.headers["Authorization"], corps)
            repondre(requete.url.encodedPath, corps, requete)
        }
        photos = photosDeTest(depot)
        return depot to Synchro(moteur, depot, version, photos) { acces }
    }

    private suspend fun Depot.ajouter(nom: String) = creer(Entite.Produit, mapOf("nom" to JsonPrimitive(nom)))

    @Test
    fun envoiePuisRecoitEtVideLaFile() = runTest {
        val (depot, synchro) = monter { chemin, corps, _ -> if (chemin == "/sync/push") accuser(corps) else pageVide() }
        depot.ajouter("Tofu fumé")
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(listOf("/sync/push", "/sync/pull"), recues.map { it.chemin }, "SYN-11 : push puis pull")
        assertEquals("Bearer jeton-de-test", recues.first().jeton)
        val mutation = Json.parseToJsonElement(recues.first().corps).jsonObject.getValue("mutations").jsonArray.single().jsonObject
        assertEquals(setOf("id", "carnet", "entite", "fiche", "hlc", "champs"), mutation.keys)
        assertEquals("carnet-1", mutation.getValue("carnet").jsonPrimitive.content)
        assertEquals(false, depot.etatSynchro.first().enAttente)
    }

    /**
     * SYN-11 : le pull renvoie l'écho de ce que ce téléphone vient d'envoyer, sans identifiant de mutation. L'écho
     * porte l'HLC déjà en place, ou une plus ancienne si le champ a changé depuis : il ne change rien.
     */
    @Test
    fun lEchoDeSesPropresMutationsNeChangeRien() = runTest {
        lateinit var depot: Depot
        lateinit var fiche: String
        val echo = mutableListOf<String>()
        val (d, synchro) = monter { chemin, corps, _ ->
            if (chemin == "/sync/push") {
                Json.parseToJsonElement(corps).jsonObject.getValue("mutations").jsonArray.map { it.jsonObject }.forEach { m ->
                    m.getValue("champs").jsonObject.forEach { (champ, valeur) ->
                        echo += """{"seq":${echo.size + 1},"carnet":"carnet-1","entite":"produit","fiche":${m["fiche"]},"champ":"$champ","valeur":$valeur,"hlc":${m["hlc"]}}"""
                    }
                }
                accuser(corps)
            } else {
                // Le nom change pendant la synchro, après l'envoi : l'écho de l'ancien nom arrive ensuite.
                depot.modifier(fiche, mapOf("nom" to JsonPrimitive("Tofu fumé doux")))
                respond("""{"changements":[${echo.joinToString()}],"curseur":${echo.size},"reste":false,"heure":0}""")
            }
        }
        depot = d
        fiche = depot.creer(Entite.Produit, mapOf("nom" to JsonPrimitive("Tofu fumé"), "avis" to JsonPrimitive("Bon.")))
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(3, echo.size)
        assertEquals(
            mapOf("nom" to JsonPrimitive("Tofu fumé doux"), "avis" to JsonPrimitive("Bon."), "creation" to JsonPrimitive(true)),
            depot.champs(fiche),
            "SYN-11 : écho sans effet",
        )
        assertEquals(listOf(setOf("nom")), depot.lot().map { it.champs.keys }, "seule la modification faite depuis reste à envoyer")
    }

    @Test
    fun sansAccesRienNePart() = runTest {
        acces = null
        val (depot, synchro) = monter { _, _, _ -> error("aucune requête attendue") }
        depot.ajouter("Tofu fumé")
        assertEquals(Issue.SansAcces, synchro.synchroniser())
        assertTrue(depot.etatSynchro.first().enAttente)
    }

    /** SYN-04 : 250 changements, pages de 100, trois pulls, rien de manqué ni de reçu deux fois. */
    @Test
    fun premierPullParPages() = runTest {
        val (depot, synchro) = monter { _, _, data ->
            val depuis = data.url.parameters["since"]!!.toInt()
            val page = ((depuis + 1)..minOf(depuis + 100, 250)).joinToString { seq ->
                """{"seq":$seq,"carnet":"carnet-1","entite":"produit","fiche":"fiche-$seq","champ":"creation","valeur":true,"hlc":"${Hlc(seq.toLong(), 0, "b")}"}"""
            }
            val fin = minOf(depuis + 100, 250)
            respond("""{"changements":[$page],"curseur":$fin,"reste":${fin < 250},"heure":0}""")
        }
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(listOf("since=0&limit=100", "since=100&limit=100", "since=200&limit=100"), recues.map { it.requete })
        assertEquals(250, depot.produits.first().size)
        assertEquals(250, depot.curseur())
    }

    // Bornes du serveur : 100 mutations et 500 champs par lot (docs/contrat-synchro.md). La création d'un produit scanné
    // porte 9 champs (tâche 29) : le lot passe à 50 mutations.
    @Test
    fun unLotResteSousLesBornesDuServeur() = runTest {
        val (depot, synchro) = monter { chemin, corps, _ -> if (chemin == "/sync/push") accuser(corps) else pageVide() }
        val complet = listOf("nom", "marque", "categorie", "avis", "lieu_achat").associateWith { JsonPrimitive("x") } +
            mapOf("note" to JsonPrimitive("bon"), "code_barres" to JsonPrimitive("2000000000008"), "off" to JsonPrimitive(true))
        repeat(130) { depot.creer(Entite.Produit, complet) }
        assertEquals(Issue.Reussie, synchro.synchroniser())
        val envois = recues.filter { it.chemin == "/sync/push" }.map { Json.parseToJsonElement(it.corps).jsonObject.getValue("mutations").jsonArray }
        assertEquals(listOf(50, 50, 30), envois.map { it.size })
        envois.forEach { lot ->
            assertTrue(lot.sumOf { it.jsonObject.getValue("champs").jsonObject.size } <= 500, "500 champs au plus")
        }
    }

    /** ERR-03 : échec passager, la file reste ; au succès suivant elle se vide. */
    @Test
    fun lesErreursPassageresGardentLaFile() = runTest {
        val pannes = listOf<MockRequestHandleScope.() -> HttpResponseData>(
            { throw IOException("pas de réseau") },
            { respond("", HttpStatusCode.InternalServerError) },
            { respond("", HttpStatusCode.TooManyRequests) },
            { respond("error code: 1103", HttpStatusCode.Forbidden) },
            { respond("<html>portail captif</html>") },
            { respond("", HttpStatusCode.Found) },
        )
        var panne: (MockRequestHandleScope.() -> HttpResponseData)? = null
        val (depot, synchro) = monter { chemin, corps, _ ->
            panne?.invoke(this) ?: if (chemin == "/sync/push") accuser(corps) else pageVide()
        }
        depot.ajouter("Tofu fumé")
        pannes.forEachIndexed { i, p ->
            panne = p
            assertEquals(Issue.Passagere, synchro.synchroniser(), "panne $i")
            assertTrue(depot.etatSynchro.first().enAttente, "panne $i")
        }
        panne = null
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(false, depot.etatSynchro.first().enAttente)
    }

    @Test
    fun jetonRevoqueArreteLaSynchro() = runTest {
        listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden).forEach { code ->
            recues.clear()
            val (depot, synchro) = monter { _, _, _ -> respond("", code) }
            depot.reprendre()
            depot.ajouter("Tofu fumé")
            assertEquals(Issue.Arretee, synchro.synchroniser())
            assertEquals(Issue.Arretee, synchro.synchroniser())
            assertEquals(1, recues.size, "ERR-03 : plus aucun envoi après $code")
            assertTrue(depot.lot().isNotEmpty(), "ERR-03 : file intacte")
            assertEquals(Arret.NonAutorise, depot.etatSynchro.first().arret)
        }
    }

    /** ERR-03 : la mutation refusée est mise de côté, les autres partent. */
    @Test
    fun uneMutationRefuseeEstMiseDeCote() = runTest {
        var refusee: String? = null
        val (depot, synchro) = monter { chemin, corps, _ ->
            when {
                chemin == "/sync/pull" -> pageVide()
                refusee == null -> {
                    refusee = ids(corps)[1]
                    respond("""{"refusee":"$refusee"}""", HttpStatusCode.UnprocessableEntity)
                }
                else -> accuser(corps)
            }
        }
        listOf("Un", "Deux", "Trois").forEach { depot.ajouter(it) }
        assertEquals(Issue.Reussie, synchro.synchroniser())
        val envois = recues.filter { it.chemin == "/sync/push" }.map { ids(it.corps) }
        assertEquals(listOf(3, 2), envois.map { it.size })
        assertTrue(refusee !in envois.last())
        val etat = depot.etatSynchro.first()
        assertEquals(listOf("Deux"), etat.refusees)
        assertEquals(false, etat.enAttente)
        assertEquals(3, depot.produits.first().size)
    }

    /**
     * ERR-03 : création refusée, la suite de la fiche n'est pas envoyée, qu'elle soit déjà en file ou écrite
     * après ; les autres fiches partent (revue Codex T1-R1 du 2026-12-19).
     */
    @Test
    fun laSuiteDUneCreationRefuseeNePartPas() = runTest {
        var refusee: String? = null
        val (depot, synchro) = monter { chemin, corps, _ ->
            when {
                chemin == "/sync/pull" -> pageVide()
                refusee == null -> {
                    refusee = ids(corps).first()
                    respond("""{"refusee":"$refusee"}""", HttpStatusCode.UnprocessableEntity)
                }
                else -> accuser(corps)
            }
        }
        val un = depot.ajouter("Un")
        depot.modifier(un, mapOf("note" to JsonPrimitive("bon")))
        depot.ajouter("Deux")
        val deux = depot.lot().last().id
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(listOf(deux), ids(recues.last { it.chemin == "/sync/push" }.corps), "ERR-03 : suite déjà en file")

        recues.clear()
        depot.modifier(un, mapOf("note" to JsonPrimitive("super")))
        assertEquals(listOf("Un"), depot.etatSynchro.first().refusees)
        depot.supprimer(un)
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(listOf("/sync/pull"), recues.map { it.chemin }, "ERR-03 : suite écrite après le refus")
        val etat = depot.etatSynchro.first()
        assertEquals(false, etat.enAttente)
        assertEquals(listOf("Un"), etat.refusees, "une seule fois, sous son nom, même supprimée")
    }

    /** ERR-03 : une modification refusée, elle, ne retient pas les suivantes de la même fiche. */
    @Test
    fun laSuiteDUneModificationRefuseePart() = runTest {
        var refusee: String? = null
        val (depot, synchro) = monter { chemin, corps, _ ->
            when {
                chemin == "/sync/pull" -> pageVide()
                refusee == null -> {
                    refusee = ids(corps)[1]
                    respond("""{"refusee":"$refusee"}""", HttpStatusCode.UnprocessableEntity)
                }
                else -> accuser(corps)
            }
        }
        val un = depot.ajouter("Un")
        depot.modifier(un, mapOf("avis" to JsonPrimitive("Trop salé.")))
        depot.modifier(un, mapOf("note" to JsonPrimitive("bon")))
        val attendues = depot.lot().map { it.id }
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(
            listOf(attendues.first(), attendues.last()),
            ids(recues.last { it.chemin == "/sync/push" }.corps),
        )
        assertEquals(listOf("Un"), depot.etatSynchro.first().refusees)
    }

    /** ERR-03 : un 400 arrête la synchro jusqu'à une nouvelle version de l'app. */
    @Test
    fun uneErreurDeLAppAttendLaVersionSuivante() = runTest {
        val (depot, synchro) = monter { _, _, _ -> respond("", HttpStatusCode.BadRequest) }
        repeat(3) { depot.ajouter("Produit $it") }
        assertEquals(Issue.Arretee, synchro.synchroniser())
        assertEquals(Arret.ErreurApp, depot.etatSynchro.first().arret)
        assertEquals(3, depot.lot().size)

        val (_, memeVersion) = monter { _, _, _ -> error("aucune requête attendue") }
        assertEquals(Issue.Arretee, memeVersion.synchroniser())

        val (_, nouvelle) = monter("2") { chemin, corps, _ -> if (chemin == "/sync/push") accuser(corps) else pageVide() }
        assertEquals(Issue.Reussie, nouvelle.synchroniser())
        assertEquals(3, ids(recues[recues.size - 2].corps).size)
        assertEquals(null, depot.etatSynchro.first().arret)
    }

    /** Un serveur qui ne progresse pas ne fait pas tourner l'app en boucle. */
    @Test
    fun unServeurQuiNAvancePasEstUnEchec() = runTest {
        val (depot, synchro) = monter { chemin, _, _ ->
            if (chemin == "/sync/push") respond("""{"acceptees":[],"heure":0}""")
            else respond("""{"changements":[],"curseur":0,"reste":true,"heure":0}""")
        }
        assertIs<Issue.Passagere>(synchro.synchroniser())
        depot.ajouter("Tofu fumé")
        assertIs<Issue.Passagere>(synchro.synchroniser())
        assertEquals(2, recues.size)
    }

    // --- Photos (SYN-12) ---

    private fun MockRequestHandleScope.accuserPhoto(chemin: String) =
        respond("""{"photo":{"cle":"${chemin.removePrefix("/photos/")}"},"heure":0}""")

    private suspend fun Depot.photo() = produits.first().single().photo

    /** SYN-12 : « retour du réseau → envoi, clé R2 enregistrée », et le fichier reste en cache. */
    @Test
    fun laPhotoPartApresSaFicheEtSaCleEstEnregistree() = runTest {
        lateinit var envoi: HttpRequestData
        var reseau = false
        val (depot, synchro) = monter { chemin, corps, data ->
            if (!reseau) throw IOException("pas de réseau")
            when {
                chemin == "/sync/push" -> accuser(corps)
                chemin.startsWith("/photos/") -> accuserPhoto(chemin).also { envoi = data }
                else -> pageVide()
            }
        }
        val id = depot.ajouter("Tofu fumé")
        photos.ajouter(id, jpegDeTest(1), off = false)
        val photo = depot.photo()!!
        assertEquals(Issue.Passagere, synchro.synchroniser())
        assertEquals(listOf(photo), depot.photosEnFile(), "hors réseau : la photo attend")

        recues.clear()
        reseau = true
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(listOf("/sync/push", "/photos/${photo.cle}", "/sync/pull"), recues.map { it.chemin })
        assertEquals("PUT", envoi.method.value)
        assertEquals("image/jpeg", envoi.body.contentType.toString())
        assertEquals(4L, envoi.body.contentLength)
        assertContentEquals(jpegDeTest(1), envoi.body.toByteArray())
        assertEquals("Bearer jeton-de-test", envoi.headers["Authorization"])
        assertEquals(photo, depot.photo())
        assertEquals(listOf(photo), depot.photosDesFiches())
        assertTrue(depot.photosEnFile().isEmpty())
        assertContentEquals(jpegDeTest(1), photos.lire(photo), "le fichier local reste en cache")
        assertEquals(false, depot.etatSynchro.first().enAttente)
    }

    /** L'accusé porte la photo gardée par le serveur, qui peut en battre une autre : elle est téléchargée aussitôt. */
    @Test
    fun laPhotoDeLAutreTelephoneGagneEtSeTelecharge() = runTest {
        lateinit var gagnante: String
        val (depot, synchro) = monter { chemin, corps, data ->
            when {
                chemin == "/sync/push" -> accuser(corps)
                data.method.value == "PUT" -> respond("""{"photo":{"cle":"$gagnante"},"heure":0}""")
                chemin.startsWith("/photos/") -> respond(jpegDeTest(7))
                else -> pageVide()
            }
        }
        val id = depot.ajouter("Tofu fumé")
        gagnante = "$id/${Hlc(9_000_000_000_000, 0, "b")}"
        photos.ajouter(id, jpegDeTest(1), off = false)
        val perdante = depot.photo()!!
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals("/photos/$gagnante", recues.last().chemin)
        assertEquals(gagnante, depot.photo()?.cle)
        assertContentEquals(jpegDeTest(7), photos.lire(depot.photo()!!))
        assertEquals(null, photos.chemin(perdante), "le fichier battu est effacé")
        recues.clear()
        synchro.synchroniser()
        assertEquals(listOf("/sync/pull"), recues.map { it.chemin }, "une photo présente ne se retélécharge pas")
    }

    /** ERR-03 : photo refusée, mise de côté et gardée ; les autres partent. */
    @Test
    fun photoRefuseeMiseDeCoteEtLeResteContinue() = runTest {
        lateinit var refusee: String
        val (depot, synchro) = monter { chemin, corps, _ ->
            when {
                chemin == "/sync/push" -> accuser(corps)
                chemin.startsWith("/photos/$refusee/") -> respond("""{"refusee":"$refusee"}""", HttpStatusCode.UnprocessableEntity)
                chemin.startsWith("/photos/") -> accuserPhoto(chemin)
                else -> pageVide()
            }
        }
        refusee = depot.ajouter("Nuggets de blé")
        val autre = depot.ajouter("Tofu fumé")
        photos.ajouter(refusee, jpegDeTest(1), off = false)
        photos.ajouter(autre, jpegDeTest(2), off = false)
        assertEquals(Issue.Reussie, synchro.synchroniser())
        val etat = depot.etatSynchro.first()
        assertEquals(listOf("Nuggets de blé"), etat.photosRefusees)
        assertEquals(false, etat.enAttente)
        assertEquals(listOf(autre), depot.photosDesFiches().map { it.fiche })
        assertContentEquals(jpegDeTest(1), photos.lire(depot.photosEnFile().single()), "elle reste sur ce téléphone")
        recues.clear()
        synchro.synchroniser()
        assertEquals(listOf("/sync/pull"), recues.map { it.chemin }, "plus renvoyée")
    }

    @Test
    fun lesAutresRefusDUnePhotoSuiventErr03() = runTest {
        var statut = HttpStatusCode.ServiceUnavailable
        val (depot, synchro) = monter { chemin, corps, _ ->
            when {
                chemin == "/sync/push" -> accuser(corps)
                chemin.startsWith("/photos/") -> respond("", statut)
                else -> pageVide()
            }
        }
        val id = depot.ajouter("Tofu fumé")
        photos.ajouter(id, jpegDeTest(), off = false)
        assertEquals(Issue.Passagere, synchro.synchroniser())
        assertEquals(1, depot.photosEnFile().size)
        statut = HttpStatusCode.Unauthorized
        synchro.synchroniser()
        assertEquals(Arret.NonAutorise, depot.etatSynchro.first().arret)
        assertEquals(1, depot.photosEnFile().size, "la file est gardée")
    }

    /** Une photo effacée du serveur entre-temps (404) n'arrête rien ; une page de portail captif n'est pas une photo. */
    @Test
    fun photosIntrouvablesOuFausses() = runTest {
        var corps = "<html>"
        var statut = HttpStatusCode.OK
        val (depot, synchro) = monter { chemin, envoye, _ ->
            when {
                chemin == "/sync/push" -> accuser(envoye)
                chemin.startsWith("/photos/") -> respond(corps, statut)
                else -> pageVide()
            }
        }
        val id = depot.ajouter("Tofu fumé")
        val cle = "$id/${Hlc(1_000, 0, "b")}"
        val valeur = Json.parseToJsonElement("""{"cle":"$cle"}""")
        depot.recevoir(listOf(Changement(1, "produit", id, "photo", valeur, Hlc(1_000, 0, "b").toString())), 1, 0)
        assertEquals(Issue.Passagere, synchro.synchroniser())
        assertEquals(null, photos.chemin(depot.photo()!!))
        corps = ""
        statut = HttpStatusCode.NotFound
        assertEquals(Issue.Reussie, synchro.synchroniser())
        assertEquals(null, photos.chemin(depot.photo()!!))
    }
}
