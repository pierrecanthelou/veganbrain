// Client simulé des tests C (docs/criteres.md, niveau C) : une base locale, une outbox et un curseur, qui
// parlent au Worker par le contrat de docs/contrat-synchro.md. Il ne fait que ce dont ces tests ont
// besoin : le vrai client, en Kotlin dans le module partagé, est dans shared/src/commonMain/kotlin/app/veganbrain/donnees/.
import { ADRESSE, type Appel } from "./outils";

type Entite = "produit" | "recette";

interface Valeur {
  valeur: unknown;
  hlc: string;
}

interface Mutation {
  id: string;
  carnet: string;
  entite: Entite;
  fiche: string;
  hlc: string;
  champs: Record<string, unknown>;
}

interface Changement {
  seq: number;
  carnet: string;
  entite: string;
  fiche: string;
  champ: string;
  valeur: unknown;
  hlc: string;
}

export class ClientSimule {
  private readonly base = new Map<string, { carnet: string; champs: Map<string, Valeur> }>();
  private outbox: Mutation[] = [];
  private curseur = 0;
  private compteur = 0;
  readonly appareil: string;
  private readonly jeton: string;
  private readonly appel: Appel;

  constructor(appareil: string, jeton: string, appel: Appel) {
    this.appareil = appareil;
    this.jeton = jeton;
    this.appel = appel;
  }

  // HLC posée par le test : `instant` en millisecondes, compteur local, identifiant d'appareil.
  private hlc(instant: number): string {
    this.compteur += 1;
    return `${String(instant).padStart(15, "0")}-${String(this.compteur).padStart(5, "0")}-${this.appareil}`;
  }

  // Écriture locale d'abord, puis une ligne d'outbox (SYN-02 viendra avec le vrai client).
  modifier(carnet: string, fiche: string, champs: Record<string, unknown>, instant: number, entite: Entite = "produit"): void {
    const hlc = this.hlc(instant);
    for (const [champ, valeur] of Object.entries(champs)) this.appliquer(carnet, fiche, champ, { valeur, hlc });
    this.outbox.push({ id: crypto.randomUUID(), carnet, entite, fiche, hlc, champs });
  }

  // LWW par champ : la valeur d'HLC la plus grande gagne. Une pierre tombale efface les autres champs et
  // aucun n'y revient (SYN-08).
  private appliquer(carnet: string, fiche: string, champ: string, nouvelle: Valeur): void {
    let ligne = this.base.get(fiche);
    if (ligne === undefined) {
      ligne = { carnet, champs: new Map() };
      this.base.set(fiche, ligne);
    }
    if (ligne.champs.has("supprimee")) return;
    if (champ === "supprimee") ligne.champs.clear();
    const actuelle = ligne.champs.get(champ);
    if (actuelle === undefined || nouvelle.hlc > actuelle.hlc) ligne.champs.set(champ, nouvelle);
  }

  private requete(chemin: string, init: RequestInit = {}): Promise<Response> {
    const entetes = new Headers(init.headers);
    entetes.set("Authorization", `Bearer ${this.jeton}`);
    return this.appel(new Request(ADRESSE + chemin, { ...init, headers: entetes }));
  }

  async pousser(): Promise<void> {
    if (this.outbox.length === 0) return;
    const reponse = await this.requete("/sync/push", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ mutations: this.outbox }),
    });
    if (reponse.status !== 200) throw new Error(`push refusé : ${reponse.status}`);
    const { acceptees } = (await reponse.json()) as { acceptees: string[] };
    this.outbox = this.outbox.filter((m) => !acceptees.includes(m.id));
  }

  // Tire les pages jusqu'au bout ; renvoie tous les changements reçus.
  async tirer(limite?: number): Promise<Changement[]> {
    const recus: Changement[] = [];
    for (;;) {
      const parametres = new URLSearchParams({ since: String(this.curseur) });
      if (limite !== undefined) parametres.set("limit", String(limite));
      const reponse = await this.requete(`/sync/pull?${parametres}`);
      if (reponse.status !== 200) throw new Error(`pull refusé : ${reponse.status}`);
      const page = (await reponse.json()) as { changements: Changement[]; curseur: number; reste: boolean };
      for (const c of page.changements) {
        this.appliquer(c.carnet, c.fiche, c.champ, { valeur: c.valeur, hlc: c.hlc });
        recus.push(c);
      }
      this.curseur = page.curseur;
      if (!page.reste) return recus;
    }
  }

  // Push puis pull (SYN-11).
  async synchroniser(): Promise<void> {
    await this.pousser();
    await this.tirer();
  }

  // Fiches d'un carnet : { fiche: { champ: valeur } }.
  etat(carnet: string): Record<string, Record<string, unknown>> {
    const etat: Record<string, Record<string, unknown>> = {};
    for (const [fiche, ligne] of this.base) {
      if (ligne.carnet !== carnet) continue;
      etat[fiche] = Object.fromEntries([...ligne.champs].map(([champ, { valeur }]) => [champ, valeur]));
    }
    return etat;
  }
}
