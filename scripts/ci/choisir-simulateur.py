"""Choix du simulateur des scripts iOS de la CI (tâches 12 et 13).

Lit sur l'entrée standard la sortie de `xcrun simctl list devices available -j` et écrit
« udid nom runtime » : le premier iPhone disponible du runtime iOS le plus récent, plutôt qu'un nom
codé en dur. Les espaces du nom sont remplacées par « _ », pour une lecture par `read`.
"""

import json
import re
import sys


def version(cle):
    m = re.search(r"iOS-(\d+)-(\d+)", cle)
    return (int(m.group(1)), int(m.group(2))) if m else None


def main():
    appareils = json.load(sys.stdin)["devices"]
    runtimes = sorted((v, k) for k in appareils if (v := version(k)))
    for v, cle in reversed(runtimes):
        iphones = [a for a in appareils[cle] if a["name"].startswith("iPhone")]
        if iphones:
            a = iphones[0]
            print(a["udid"], a["name"].replace(" ", "_"), "iOS-%d.%d" % v)
            return 0
    print("Aucun simulateur iPhone disponible", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
