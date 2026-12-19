package app.veganbrain.domaine

import kotlin.test.Test
import kotlin.test.assertEquals

/** Limite de saisie de FPR-06 et RCT-02 (docs/criteres.md), en points de code. */
class TexteSaisiTest {
    private val emoji = "\uD83D\uDE00"

    @Test
    fun coupeA10000() {
        val texte = "a".repeat(10_000)
        assertEquals(texte, TexteSaisi.limiter(texte + "b".repeat(50)))
        assertEquals(texte, TexteSaisi.limiter(texte))
    }

    @Test
    fun unEmojiCompteAutantQuUneLettre() {
        val texte = emoji.repeat(10_000)
        assertEquals(texte, TexteSaisi.limiter(texte))
        assertEquals(texte, TexteSaisi.limiter(texte + emoji))
        assertEquals("a".repeat(9_999) + emoji, TexteSaisi.limiter("a".repeat(9_999) + emoji + emoji))
    }
}
