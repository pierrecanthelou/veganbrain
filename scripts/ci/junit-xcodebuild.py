"""Rapport JUnit tiré du journal de `xcodebuild test` (tâche 13), pour scripts/ci/resume-tests.py.

Usage : junit-xcodebuild.py <journal> <rapport.xml>

XCTest écrit une ligne par cas réussi, de la forme
  Test Case '-[VeganBrainTests.JetonsTests testChaqueCouleur…]' passed (0.012 seconds).
et une ligne par assertion en échec, de la forme
  <fichier>:<ligne>: error: -[VeganBrainTests.JetonsTests testChaqueCouleur…] : <message>
(motifs TestCasePassedCaptureGroup et FailingTestCaptureGroup de cpisciotta/xcbeautify, Sources/XcbeautifyLib/
CaptureGroups.swift sur main, relus le 2026-11-28 ; les tests parallèles, au format différent, sont coupés
par `-parallel-testing-enabled NO`). Un cas est réussi s'il a sa ligne « passed » et aucune ligne
« error » ; il est en échec s'il a une ligne « error » ou une ligne « failed ».
Une suite par classe ; un cas absent du journal (plantage, build en échec) est absent du rapport,
et resume-tests.py le signale comme suite exigée absente.
"""

import re
import sys
import xml.etree.ElementTree as ET

CAS = re.compile(r"^\s*Test Case '-\[(\S+) (\S+)\]' (passed|failed|skipped) \((\d+\.\d+) seconds\)")
ERREUR = re.compile(r"^\s*(.+?:\d+): error: -\[(\S+) (\S+)\] : (.*)$")


def main(journal, rapport):
    cas = {}  # (classe, methode) -> (etat, duree)
    erreurs = {}  # (classe, methode) -> [messages]
    with open(journal, encoding="utf-8", errors="replace") as f:
        for ligne in f:
            if m := CAS.match(ligne):
                cas[(m.group(1), m.group(2))] = (m.group(3), m.group(4))
            elif m := ERREUR.match(ligne):
                erreurs.setdefault((m.group(2), m.group(3)), []).append(f"{m.group(1)}: {m.group(4)}")

    for cle in erreurs:  # une assertion en échec l'emporte sur une ligne « passed »
        cas[cle] = ("failed", cas.get(cle, ("", "0"))[1])

    racine = ET.Element("testsuites")
    classes = sorted({classe for classe, _ in cas})
    for classe in classes:
        membres = sorted((methode, cas[(c, methode)]) for c, methode in cas if c == classe)
        suite = ET.SubElement(
            racine,
            "testsuite",
            name=classe,
            tests=str(len(membres)),
            failures=str(sum(1 for _, (etat, _) in membres if etat == "failed")),
            errors="0",
            skipped=str(sum(1 for _, (etat, _) in membres if etat == "skipped")),
        )
        for methode, (etat, duree) in membres:
            element = ET.SubElement(suite, "testcase", classname=classe, name=methode, time=duree)
            if etat == "failed":
                messages = erreurs.get((classe, methode), ["échec sans message dans le journal"])
                echec = ET.SubElement(element, "failure", message=messages[0])
                echec.text = "\n".join(messages)
            elif etat == "skipped":
                ET.SubElement(element, "skipped")
    ET.ElementTree(racine).write(rapport, encoding="utf-8", xml_declaration=True)
    print(f"{len(cas)} cas lus dans {journal}, rapport {rapport}")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2]))
