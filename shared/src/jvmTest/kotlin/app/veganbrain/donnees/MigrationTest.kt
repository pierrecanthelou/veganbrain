package app.veganbrain.donnees

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.veganbrain.donnees.sql.BaseCarnet
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * La base des téléphones déjà installés (tranche 1, version 1 du schéma ; tranche 2, version 2) reçoit les tables des
 * tranches suivantes par les migrations 1.sqm et 2.sqm : sans elles, la mise à jour de l'app planterait à la première
 * écriture dans ces tables.
 */
class MigrationTest {
    @Test
    fun laVersionUnRecoitLesTablesDesTranchesDeuxEtTrois() {
        val pilote = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BaseCarnet.Schema.create(pilote)
        // Retour à la version 1 : le schéma de la tranche 1, sans les tables des tranches 2 et 3.
        pilote.execute(null, "DROP TABLE preremplissage", 0)
        pilote.execute(null, "DROP TABLE compteur_off", 0)
        pilote.execute(null, "DROP TABLE photo_upload", 0)

        BaseCarnet.Schema.migrate(pilote, 1, BaseCarnet.Schema.version)

        assertEquals(3L, BaseCarnet.Schema.version)
        val requetes = BaseCarnet(pilote).carnetQueries
        requetes.entrerEnPreremplissage("produit", "2000000000008", 0)
        requetes.compterTrouve("2026-12")
        assertEquals(1, requetes.fileDePreremplissage().executeAsList().size)
        assertEquals(1L, requetes.compteurs("2026-12").executeAsOne().trouves)
        requetes.mettrePhotoEnFile("produit", "produit/hlc", 0)
        assertEquals("produit/hlc", requetes.fileDePhotos().executeAsOne().cle)
    }

    @Test
    fun laVersionDeuxRecoitLaFileDePhotos() {
        val pilote = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BaseCarnet.Schema.create(pilote)
        pilote.execute(null, "DROP TABLE photo_upload", 0)

        BaseCarnet.Schema.migrate(pilote, 2, BaseCarnet.Schema.version)

        val requetes = BaseCarnet(pilote).carnetQueries
        requetes.mettrePhotoEnFile("produit", "produit/hlc", 0)
        assertEquals(1, requetes.fileDePhotos().executeAsList().size)
    }
}
