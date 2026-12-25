-- Photos (tranche 3, tâche 30, SYN-12, SYN-16, SUP-03) : l'image est dans R2, sa clé dans le champ `photo` de la
-- fiche. Clés R2 dont l'objet n'a plus de fiche : ancienne photo remplacée, fiche supprimée, envoi arrivé trop tard.
-- Écrites dans la transaction qui les rend inutiles, retirées une fois l'objet effacé : un incident R2 entre les deux
-- ne laisse pas d'objet oublié. Une clé entrée ici ne redevient jamais celle d'une fiche.
CREATE TABLE photos_a_effacer (
  cle TEXT PRIMARY KEY
);
