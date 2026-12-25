// Formes communes à la synchro et aux photos (docs/contrat-synchro.md).

// HLC : millisecondes sur 15 chiffres, compteur sur 5 chiffres, identifiant d'appareil. À largeur fixe,
// l'ordre des chaînes est celui de (instant, compteur, appareil) : le plus grand gagne (SYN-05).
export const FORME_HLC = /^\d{15}-\d{5}-[A-Za-z0-9_-]{1,64}$/;
// Une fiche est identifiée par un UUID créé sur le téléphone (SYN-01).
export const FORME_UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
