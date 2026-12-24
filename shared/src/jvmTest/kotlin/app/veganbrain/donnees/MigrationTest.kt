package app.veganbrain.donnees

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.veganbrain.donnees.sql.BaseCarnet
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * La base des téléphones déjà installés (tranche 1, version 1 du schéma) reçoit les tables de la tranche 2 par la
 * migration 1.sqm : sans elle, la mise à jour de l'app planterait à la première écriture dans ces tables.
 */
class MigrationTest {
    @Test
    fun laVersionUnRecoitLesTablesDeLaTrancheDeux() {
        val pilote = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BaseCarnet.Schema.create(pilote)
        // Retour à la version 1 : le schéma de la tranche 1, sans les tables de la tranche 2.
        pilote.execute(null, "DROP TABLE preremplissage", 0)
        pilote.execute(null, "DROP TABLE compteur_off", 0)

        BaseCarnet.Schema.migrate(pilote, 1, BaseCarnet.Schema.version)

        assertEquals(2L, BaseCarnet.Schema.version)
        val requetes = BaseCarnet(pilote).carnetQueries
        requetes.entrerEnPreremplissage("produit", "2000000000008", 0)
        requetes.compterTrouve("2026-12")
        assertEquals(1, requetes.fileDePreremplissage().executeAsList().size)
        assertEquals(1L, requetes.compteurs("2026-12").executeAsOne().trouves)
    }
}
