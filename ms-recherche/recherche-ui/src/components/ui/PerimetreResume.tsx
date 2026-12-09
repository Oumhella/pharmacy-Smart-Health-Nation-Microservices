// Affichage en lecture seule d'un périmètre structuré (espace Comité ; réutilisable par l'espace Chercheur).
import {
  LIBELLES_DOMAINE,
  LIBELLES_REGION,
  LIBELLES_SEXE,
  formaterCode,
  type PerimetreRecherche,
} from "../../types/perimetre";

// Dates du périmètre sans heure : formatées en UTC pour ne jamais décaler d'un jour.
const dateJour = new Intl.DateTimeFormat("fr-MA", { day: "numeric", month: "long", year: "numeric", timeZone: "UTC" });
const formaterJour = (iso: string) => dateJour.format(new Date(`${iso}T00:00:00Z`));

/** Borne basse d'une tranche : "40-44" → 40, "85+" → 85. */
const debutTranche = (tranche: string) => Number.parseInt(tranche, 10);

/** ["40-44", "45-49"] → "de 40 à 49 ans" si les tranches se suivent, sinon la liste. */
export function formaterTranches(tranches: string[]): string {
  if (tranches.length === 0) return "Tous âges";
  const triees = [...tranches].sort((a, b) => debutTranche(a) - debutTranche(b));
  const contigues = triees.every((t, i) => i === 0 || debutTranche(t) === debutTranche(triees[i - 1]) + 5);
  const derniere = triees[triees.length - 1];
  if (contigues && triees.length > 1) {
    const debut = debutTranche(triees[0]);
    return derniere === "85+" ? `${debut} ans et plus` : `de ${debut} à ${debutTranche(derniere) + 4} ans`;
  }
  return triees.map((t) => (t === "85+" ? "85 ans et plus" : `${t.replace("-", " à ")} ans`)).join(", ");
}

function Etiquettes({ valeurs, siVide }: { valeurs: string[]; siVide: string }) {
  if (valeurs.length === 0) return <span className="detail-empty">{siVide}</span>;
  return (
    <ul className="tag-list">
      {valeurs.map((valeur) => (
        <li key={valeur} className="tag">
          {valeur}
        </li>
      ))}
    </ul>
  );
}

export default function PerimetreResume({ perimetre }: { perimetre: PerimetreRecherche }) {
  const sexes =
    perimetre.sexes.length === 0 || perimetre.sexes.length === 2
      ? "Hommes et femmes"
      : perimetre.sexes.map((s) => LIBELLES_SEXE[s]).join(", ");

  return (
    <dl className="info-list perimetre-list">
      <div>
        <dt>Régions</dt>
        <dd>
          <Etiquettes valeurs={perimetre.regions.map((r) => LIBELLES_REGION[r])} siVide="Aucune" />
        </dd>
      </div>
      <div>
        <dt>Période</dt>
        <dd>
          Du {formaterJour(perimetre.periode.debut)} au {formaterJour(perimetre.periode.fin)}
        </dd>
      </div>
      <div>
        <dt>Population</dt>
        <dd>
          {sexes} · {formaterTranches(perimetre.tranchesAge)}
        </dd>
      </div>
      <div>
        <dt>Diagnostics</dt>
        <dd>
          <Etiquettes valeurs={perimetre.diagnostics.map(formaterCode)} siVide="Tous diagnostics" />
        </dd>
      </div>
      <div>
        <dt>Mesures</dt>
        <dd>
          <Etiquettes valeurs={perimetre.mesures.map(formaterCode)} siVide="Aucun filtre" />
        </dd>
      </div>
      <div>
        <dt>Médicaments</dt>
        <dd>
          <Etiquettes valeurs={perimetre.medicaments.map(formaterCode)} siVide="Aucun filtre" />
        </dd>
      </div>
      <div>
        <dt>Données demandées</dt>
        <dd>
          <Etiquettes valeurs={perimetre.domaines.map((d) => LIBELLES_DOMAINE[d])} siVide="Aucune" />
        </dd>
      </div>
    </dl>
  );
}
