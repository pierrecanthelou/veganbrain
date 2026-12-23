-- Codes de liaison d'un téléphone (tâche 28, SYN-18) : créés par scripts/serveur.sh, échangés une fois
-- contre un jeton d'appareil par POST /appareils. D1 ne garde que l'empreinte SHA-256 du code, en hexadécimal.
-- `expire_le` en millisecondes ; `essais` compte les codes faux reçus pendant que celui-ci est valable.
CREATE TABLE liaisons (
  empreinte TEXT PRIMARY KEY,
  utilisateur TEXT NOT NULL,
  carnet TEXT NOT NULL REFERENCES carnets (id),
  expire_le INTEGER NOT NULL,
  essais INTEGER NOT NULL DEFAULT 0
);
