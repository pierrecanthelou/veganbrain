-- Appareils enrôlés (tâche 19, docs/cadrage.md:129, option d) : un jeton aléatoire par téléphone.
-- D1 ne garde que l'empreinte SHA-256 du jeton, en hexadécimal, jamais le jeton.
-- Révoquer un appareil = supprimer sa ligne.
CREATE TABLE appareils (
  id TEXT PRIMARY KEY,
  utilisateur TEXT NOT NULL,
  empreinte TEXT NOT NULL UNIQUE,
  cree_le TEXT NOT NULL
);
