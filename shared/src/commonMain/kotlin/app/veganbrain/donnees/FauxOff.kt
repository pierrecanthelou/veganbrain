package app.veganbrain.donnees

import app.veganbrain.domaine.ProduitOff
import kotlinx.coroutines.delay
import kotlin.io.encoding.Base64

/**
 * Faux serveur Open Food Facts du build de test (docs/criteres.md:34, choix annoncé) : l'app de debug sur simulateur
 * le branche à la place du client réel, pour le scan et pour le préremplissage différé. Trois codes fixés, tous à usage
 * interne (préfixe 2, jamais attribué à un produit du commerce) : trouvé (SCN-07), sans réponse (SCN-09) ; tout autre
 * code est inconnu (SCN-08). La réponse arrive après 300 ms, le temps de voir l'indicateur d'attente (SCN-03).
 * Le produit trouvé a une image, dessinée pour l'essai (FPR-09).
 */
class FauxOff : SourceOff {
    override suspend fun lire(code: String): ReponseOff {
        delay(ATTENTE_MS)
        return when (code) {
            TROUVE -> ReponseOff.Trouve(ProduitOff("Tofu fumé d'essai", "Atelier d'essai", "Tofu", IMAGE))
            SANS_REPONSE -> ReponseOff.SansReponse
            else -> ReponseOff.Inconnu
        }
    }

    override suspend fun image(adresse: String): ByteArray? {
        delay(ATTENTE_MS)
        return if (adresse == IMAGE) Base64.decode(JPEG) else null
    }

    companion object {
        const val IMAGE = "image-d-essai"
        const val TROUVE = "2000000000008"
        const val INCONNU = "2000000000015"
        const val SANS_REPONSE = "2000000000022"
        const val ATTENTE_MS = 300L

        private const val JPEG =
            "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDABIMDRANCxIQDhAUExIVGywdGxgYGzYnKSAsQDlEQz85Pj1HUGZXR0thTT0+WXlaYWltcnNyRVV9hn" +
            "xvhWZwcm7/2wBDARMUFBsXGzQdHTRuST5Jbm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm5ubm7/wAARCADw" +
            "AUADASIAAhEBAxEB/8QAGgABAQEBAQEBAAAAAAAAAAAAAAQFAgMBBv/EADMQAAIBAgEHDQEAAwEBAAAAAAABAgMRBAUSFCEiMbETFTM0QVFTY3" +
            "KBkqLhcUJSoTJh/8QAGAEBAQEBAQAAAAAAAAAAAAAAAAMBAgT/xAAbEQEAAgMBAQAAAAAAAAAAAAAAAQISITERQf/aAAwDAQACEQMRAD8A/UAA" +
            "86gAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAeVfEU6Ebzev/AFW8NeoIHlRXdqV12XkfOdPJ+34c5Q3GWgDP" +
            "508n7fg508n7fgygxloAz+dPJ+34OdPJ+34MoMZaAM/nTyft+DnTyft+DKDGWgDP508n7fg508n7fgygxloAz+dPJ+34OdPJ+34MoMZaAM/nTy" +
            "ft+DnTyft+DKDGWgDP508n7fg508n7fgygxloAz+dPJ+34OdPJ+34MoMZaAM/nTyft+DnTyft+DKDGWgDxoYulX1Rdpd0t7PY6ZwAAYAAAAAAA" +
            "AAAAAAAAAAADmrNUqUpv/FX37zDqTdSpKct8nc1sf1Op7cUY5O6tIAUYekms+Sv3IoOHXrPBTPFZuI5LMvrSvfvPcHrPBoHjiMRyGbs52dftsD" +
            "1KC+Es+EZWtdXPo8PWeC2tU5Kk52vbsPmHrctByzc2ztvuD1GDQA8PWeCnD4rlpuOZm2V99z3B6zwaB4TxWbiOSzL60r37wepgaAHh6zwaB44i" +
            "knFyirNb/wD6D1Mm0007Nbmjaw1bl6EZuye5pdjMQ1Ml9Wl63wR3Trm/FgAKJAAAAAAAAAAAAAAAAAAAnx/U6ntxRjmxj+p1PbijHJ36rTizD9" +
            "DH3PQ88P0Mfc9DlqCntZQedr2nvLyDA7WIbet5rd2XgkIcoN8tFX1ZpcQV9rHpPWs6KswQvSSVkrJAACfHtqgrPfI6waSw0bLffieWUG7U1fVr" +
            "KKCSoQsrbKA7Oazaozadmos6PLFtrDTs7buIHhk9K9R216iwmyelyMnbXnFIJCCntZQedr2nvLyDA7WIbet5rd2BeAABzU6OX8Z0c1Ojl/GBCa" +
            "mS+rS9b4IyzUyX1aXrfBG06y/FgAKpAAAAAAAAAAAAAAAAAAAnx/U6ntxRjmxj+p1PbijHJ36rTizD9DH3Oqzaozadmos5w/Qx9z5i21hp2dt3" +
            "E5a8MnpXqO2vUWE2T0uRk7a84pBIQU9rKDzte095eQYHaxDb1vNbuwLwABDlBvloq+rNLkklZKyRBX2sek9azoqzLwBPj21QVnvkUEmUG7U1fV" +
            "rBD1waSw0bLffiexxQSVCFlbZR2BzWbVGbTs1FkuT0r1HbXqPfFtrDTs7buJ55PS5GTtrzgfFIAAHNTo5fxnRzU6OX8YEJqZL6tL1vgjLNTJfV" +
            "pet8EbTrL8WAAqkAAAAAAAAAAAAAAAAAACfH9Tqe3FGObGP6nU9uKMcnfqtOLMP0Mfc88e2qCs98j0w/Qx9zwyg3amr6tZy369cGksNGy334ns" +
            "cUElQhZW2Udgc1m1Rm07NRZLk9K9R216j3xbaw07O27ieeT0uRk7a84HxSAAIKe1lB52vae8vIMDtYht63mt3ZeCQhyg3y0VfVmlxBX2sek9az" +
            "oqzBC9JJWSskAAJ8e2qCs98jrBpLDRst9+J5ZQbtTV9WsooJKhCytsoDsAADmp0cv4zo5qdHL+MCE1Ml9Wl63wRlmpkvq0vW+CNp1l+LAAVSAA" +
            "AAAAAAAAAAAAAAAABPj+p1PbijHNjH9Tqe3FGOTv1WnFmH6GPuS5Qb5WK7FG5Vh+hj7kmI28aoy1q6Xscul8UoxSW5KyAAYnxzaoWXbKzOsEks" +
            "NFrtbbPLKDebBdjbZRh0o0IJf6pgdnNVuNKbW9RbR0eWKbjhptd1gJ8npZ032pJFpNk9LkpPtcrFIJCCG3lDa17T/wCbi8gwW3iXKWt2b9wLwA" +
            "BDlBvlYrsUbl0UoxSW5KyIMRt41RlrV0vYvAAAAc1Ojl/GdHNTo5fxgQmpkvq0vW+CMs1Ml9Wl63wRtOsvxYACqQAAAAAAAAAAAAAAAAAAJ8f1" +
            "Op7cUY5sY/qdT24oxyd+q04sw/Qx9ySG3lDa17T/AObivD9DH3JMFt4lylrdm/c5dLwAGIcoN8rFdijcuilGKS3JWRBiNvGqMtaul7F4Anxzao" +
            "WXbKzKCTKDebBdjbYIeuCSWGi12ttnscYdKNCCX+qZ2BzVbjSm1vUW0SZPSzpvtSSKMU3HDTa7rHnk9LkpPtcrAUgACCG3lDa17T/5uLyDBbeJ" +
            "cpa3Zv3LwSAAAc1Ojl/GdHNTo5fxgQmpkvq0vW+CMs1Ml9Wl63wRtOsvxYACqQAAAAAAAAAAAAAAAAAAJ8f1Op7cUY5sY/qdT24oxyd+q04qg3" +
            "HCNreoto8MnpZ032pJHpnN4OUYXclqsv6fcDTcKcnKLjJvtOXSgABiCG3lDa17T/5uLyLCU56Q51ISTs3dq2stBIQ5Qb5WK7FG5cRV6c6mLV4S" +
            "cLpXtqsCFsUoxSW5KyAAE+ObVCy7ZWZ1gklhotdrbZxjozlGChFtXbdlc9qEcyjBWtq1oDs5qtxpTa3qLaOjzxOdyE1BNtq2pATZPSzpvtSSLS" +
            "fA03CnJyi4yb7SgEgAAHNTo5fxnRxWko0pX7VYCI1Ml9Wl63wRlmpkvq0vW+CNp1l+LAAVSAAAAAAAAAAAAAAAAAAB5YuDqYapFb7XVl3azEP0" +
            "BBi8A5SlUo623dxZxaPdu6z5pnxk4O8XZnrpU+6J8eGrJtclPV3RZ80et4VT4sntTTrSp90RpU+6Jzo9bwqnxY0et4VT4s3Zp1pU+6I0qfdE50" +
            "et4VT4saPW8Kp8WNmnWlT7ojSp90TnR63hVPixo9bwqnxY2adaVPuiNKn3ROdHreFU+LGj1vCqfFjZp1pU+6I0qfdE50et4VT4saPW8Kp8WNmn" +
            "WlT7ojSp90TnR63hVPixo9bwqnxY2adaVPuiNKn3ROdHreFU+LGj1vCqfFjZp1pU+6I0qfdE50et4VT4saPW8Kp8WNmnWlT7onnOpKo7yZ1o9b" +
            "wqnxY0et4VT4szZp5mvk6DhhU3/k87cTYfJ0nK9fZSf/ldppFKx9cWt8AAdpgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAP/2Q=="
    }
}
