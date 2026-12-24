package app.veganbrain.domaine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * SCN-16 (docs/criteres.md:84), clé de contrôle seulement (tâche 17) : un code saisi n'a sa clé juste que
 * s'il a 8 ou 13 chiffres et que son dernier chiffre est la clé GS1 des autres.
 *
 * Algorithme : GS1 General Specifications, Release 26.0 (janvier 2026), §7.9.1 « Standard check digit
 * calculations for GS1 data structures », table 7-8 : chaque position, comptée depuis la droite sans la
 * clé, est multipliée par 3 puis 1 en alternance (la plus proche de la clé par 3) ; la clé est la
 * différence entre la somme et le multiple de dix égal ou supérieur.
 * Trois refus tranchés à la tâche 24 (SCN-16) : longueur, clé, code fait de zéros. Leurs tests viennent avec la
 * tranche du scan ; le sens du préfixe 2 reste non vérifié.
 */
class CodeBarresTest {

    @Test
    fun exemplesDeScn16() {
        assertTrue(CodeBarres.cleJuste("2000000000008"), "EAN-13 de l'exemple accepté")
        assertFalse(CodeBarres.cleJuste("2000000000009"), "EAN-13 à la clé fausse")
        assertTrue(CodeBarres.cleJuste("20000004"), "EAN-8 de l'exemple accepté")
        assertFalse(CodeBarres.cleJuste("12345"), "5 chiffres")
    }

    @Test
    fun calculDeLaCleSelonGs1() {
        // 13 chiffres : poids 1 sur la première position, 3 sur la deuxième… 3 sur la douzième.
        assertEquals(8, CodeBarres.cle("200000000000"))
        assertEquals(4, CodeBarres.cle("020000000000"))
        assertEquals(3, CodeBarres.cle("000000000009"))
        // 8 chiffres : poids 3 sur la première position… 3 sur la septième.
        assertEquals(4, CodeBarres.cle("2000000"))
        assertEquals(8, CodeBarres.cle("0200000"))
        // Somme multiple de dix : clé 0, et non 10. 2 × 1 + 6 × 3 = 20.
        assertEquals(0, CodeBarres.cle("260000000000"))
        // Toutes les positions comptent : 1+2×3+3+4×3+5+6×3+7+8×3+9+0+1+2×3 = 92 → 8.
        assertEquals(8, CodeBarres.cle("123456789012"))
        // 7×3+3+5×3+1+3×3+5+3×3 = 63 → 7.
        assertEquals(7, CodeBarres.cle("7351353"))
    }

    @Test
    fun seuleLaBonneCleEstAcceptee() {
        (0..9).forEach { chiffre ->
            assertEquals(chiffre == 8, CodeBarres.cleJuste("123456789012$chiffre"), "123456789012$chiffre")
            assertEquals(chiffre == 7, CodeBarres.cleJuste("7351353$chiffre"), "7351353$chiffre")
        }
        assertTrue(CodeBarres.cleJuste("2600000000000"), "clé 0")
    }

    @Test
    fun ilFautHuitOuTreizeChiffres() {
        listOf("", "2", "2000004", "200000004", "200000000008", "20000000000008", "000000000000000000")
            .forEach { assertFalse(CodeBarres.cleJuste(it), "« $it » : ${it.length} chiffres") }
    }

    @Test
    fun leCalculRefuseCeQuiNEstPasUnChiffre() {
        // « / » et « : » encadrent « 0 » et « 9 » dans la table ASCII.
        listOf("", "/", ":", "12a", "2000000:", "/000000").forEach { entree ->
            assertFailsWith<IllegalArgumentException>("« $entree »") { CodeBarres.cle(entree) }
        }
    }

    @Test
    fun seulsLesChiffresAsciiComptent() {
        listOf(
            "200000000000A", // lettre
            "200000 000008", // espace, 13 caractères
            " 200000000008", // espace devant, 13 caractères
            "200000000008\n", // retour à la ligne, 13 caractères
            "+2000004", // signe, 8 caractères
            "２０００００００００００８", // chiffres pleine chasse, que Char.isDigit() accepte, 13 caractères
            "٢٠٠٠٠٠٠٤", // chiffres arabes-indiens, 8 caractères
            "/2000000", "2000000:", "2000:004", // voisins ASCII de « 0 » et « 9 », 8 caractères
        ).forEach { assertFalse(CodeBarres.cleJuste(it), "« $it »") }
    }

    // SCN-16 : trois refus distincts, un seul message à la fois (longueur, puis zéros, puis clé). Champ vide : grisé
    // sans message.
    @Test
    fun refusDeLaSaisie() {
        val longueur = "Un code-barres a 8 ou 13 chiffres."
        val zeros = "Un code-barres ne peut pas être fait que de zéros."
        val cle = "Code non valide : vérifiez les chiffres."
        mapOf(
            "2000000000008" to null,
            "20000004" to null,
            "3017620422003" to null,
            "2000000000009" to cle,
            "20000005" to cle,
            "12345" to longueur,
            "2" to longueur,
            "200000000000" to longueur,
            "20000000000008" to longueur,
            "0000000000000" to zeros,
            "00000000" to zeros,
            "000000000" to longueur,
            "200000000000A" to cle,
        ).forEach { (code, attendu) -> assertEquals(attendu, CodeBarres.refus(code), "« $code »") }
        assertEquals(null, CodeBarres.refus(""), "champ vide : pas de message")
    }

    @Test
    fun seulUnCodeSansRefusEstAccepte() {
        assertTrue(CodeBarres.accepte("2000000000008"))
        assertTrue(CodeBarres.accepte("20000004"))
        listOf("", "2000000000009", "12345", "0000000000000", "00000000").forEach {
            assertFalse(CodeBarres.accepte(it), "« $it »")
        }
    }
}
