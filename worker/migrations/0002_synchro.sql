-- Synchro, premier contrat (tâche 22, docs/contrat-synchro.md) : juste ce qu'il faut à SYN-06 et SYN-13.
-- Les données sont rangées par carnet (SYN-13) ; un utilisateur voit les carnets dont il est membre.
CREATE TABLE carnets (
  id TEXT PRIMARY KEY
);

CREATE TABLE membres (
  carnet TEXT NOT NULL REFERENCES carnets (id),
  utilisateur TEXT NOT NULL,
  PRIMARY KEY (carnet, utilisateur)
);

-- Une fiche (produit) appartient à un seul carnet, fixé à sa création.
CREATE TABLE fiches (
  id TEXT PRIMARY KEY,
  carnet TEXT NOT NULL REFERENCES carnets (id),
  entite TEXT NOT NULL
);

-- Une ligne par champ de fiche (LWW par champ, docs/cadrage.md:211) : deux champs différents modifiés des
-- deux côtés ne s'écrasent pas (SYN-06). `valeur` est la valeur en JSON ; `hlc` l'horodatage de la
-- modification qui l'a posée ; `seq` la séquence serveur de ce changement, lue par le pull (SYN-04).
CREATE TABLE champs (
  fiche TEXT NOT NULL REFERENCES fiches (id),
  champ TEXT NOT NULL,
  valeur TEXT NOT NULL,
  hlc TEXT NOT NULL,
  seq INTEGER NOT NULL UNIQUE,
  PRIMARY KEY (fiche, champ)
);

-- Dernière séquence attribuée. Une seule ligne.
CREATE TABLE compteur (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  valeur INTEGER NOT NULL
);
INSERT INTO compteur (id, valeur) VALUES (1, 0);
