// Données simulées de l'espace Chercheur (mode démo, VITE_USE_MOCKS=true).
// Reproduit les règles du backend : statut initial SOUMIS, projet propre à un chercheur,
// 404 si le projet n'existe pas.
import { ApiError } from "./client";
import type {
  CreerProjetRequest,
  PageResponse,
  ProjetDetail,
  ProjetResume,
  StatistiquesProjet,
  StatutProjet,
} from "../types/projet";

const daysAgo = (days: number) => new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString();

let projets: ProjetDetail[] = [
  {
    id: 1,
    titre: "Complications du diabète de type 2 chez l'adulte",
    description:
      "Étude rétrospective des complications micro- et macrovasculaires chez les patients diabétiques de type 2 suivis dans les CHU.",
    objectif: "Identifier les facteurs associés aux amputations et aux rétinopathies sévères.",
    statut: "SOUMIS",
    perimetre:
      "La population diabétique de type 2 est concentrée dans ces deux régions urbaines ; la période couvre le déploiement du dossier patient informatisé.",
    perimetreStructure: {
      regions: ["RABAT_SALE_KENITRA", "TANGER_TETOUAN_AL_HOCEIMA"],
      periode: { debut: "2020-01-01", fin: "2025-06-30" },
      sexes: [],
      tranchesAge: ["35-39", "40-44", "45-49", "50-54", "55-59", "60-64", "65-69", "70-74"],
      diagnostics: ["http://snomed.info/sct|44054006"],
      mesures: ["http://loinc.org|4548-4"],
      medicaments: ["http://www.nlm.nih.gov/research/umls/rxnorm|6809"],
      domaines: ["PERSON", "VISIT", "CONDITION", "MEASUREMENT", "DRUG"],
    },
    dateSoumission: daysAgo(6),
    dateMiseAJour: daysAgo(6),
    decisions: [],
  },
  {
    id: 2,
    titre: "Suivi de l'hypertension artérielle en soins primaires",
    description: "Analyse de la progression de l'insuffisance rénale chez les patients hypertendus.",
    objectif: "Mesurer l'effet du contrôle tensionnel sur le débit de filtration glomérulaire.",
    statut: "EN_EVALUATION",
    perimetre: "Cohorte suivie en centres de santé de la région de Fès, sur une période de sept ans.",
    perimetreStructure: {
      regions: ["FES_MEKNES"],
      periode: { debut: "2018-01-01", fin: "2025-01-01" },
      sexes: ["HOMME", "FEMME"],
      tranchesAge: ["45-49", "50-54", "55-59", "60-64", "65-69", "70-74", "75-79"],
      diagnostics: ["http://snomed.info/sct|59621000"],
      mesures: [],
      medicaments: [],
      domaines: ["PERSON", "VISIT", "MEASUREMENT"],
    },
    dateSoumission: daysAgo(10),
    dateMiseAJour: daysAgo(2),
    decisions: [],
  },
  {
    id: 3,
    titre: "Dépistage du cancer du col de l'utérus",
    description: "Évaluation de la couverture du dépistage et du délai de prise en charge.",
    objectif: "Réduire le délai entre dépistage positif et première consultation spécialisée.",
    statut: "ACCEPTE",
    perimetre:
      "Le programme national cible les femmes de 25 à 64 ans dans les régions couvertes par les centres pilotes.",
    perimetreStructure: {
      regions: ["RABAT_SALE_KENITRA", "FES_MEKNES"],
      periode: { debut: "2021-01-01", fin: "2025-12-31" },
      sexes: ["FEMME"],
      tranchesAge: ["25-29", "30-34", "35-39", "40-44", "45-49", "50-54", "55-59", "60-64"],
      diagnostics: ["http://snomed.info/sct|363354003"],
      mesures: [],
      medicaments: [],
      domaines: ["PERSON", "CONDITION"],
    },
    dateSoumission: daysAgo(20),
    dateMiseAJour: daysAgo(12),
    decisions: [
      {
        id: 1,
        projetId: 3,
        decision: "ACCEPTE",
        commentaire: "Protocole clair, périmètre proportionné.",
        membreComiteId: "membre-comite-1",
        dateDecision: daysAgo(12),
      },
    ],
  },
];

let prochainId = projets.length + 1;

/** Latence simulée pour voir les états de chargement. */
function attendre<T>(valeur: T): Promise<T> {
  return new Promise((resolve) => setTimeout(() => resolve(structuredClone(valeur)), 300));
}

/** Résumé d'un projet tel que renvoyé par la liste (sans le périmètre ni les décisions). */
const enResume = ({ id, titre, statut, dateSoumission }: ProjetDetail): ProjetResume => ({
  id,
  titre,
  statut,
  dateSoumission,
});

/** Du plus récent au plus ancien, comme le tri serveur. */
const parDateDesc = (a: ProjetDetail, b: ProjetDetail) => b.dateSoumission.localeCompare(a.dateSoumission);

export async function listerMesProjetsMock(
  statut: StatutProjet | null,
  page: number,
  taille: number,
): Promise<PageResponse<ProjetResume>> {
  const filtres = (statut ? projets.filter((p) => p.statut === statut) : projets).sort(parDateDesc);
  const total = filtres.length;
  const totalPages = Math.ceil(total / taille);
  const pageCourante = Math.min(Math.max(1, page), Math.max(1, totalPages));
  const debut = (pageCourante - 1) * taille;
  const contenu = filtres.slice(debut, debut + taille).map(enResume);
  return attendre({ contenu, page: pageCourante, taillePage: taille, total, totalPages });
}

export async function statistiquesProjetsMock(): Promise<StatistiquesProjet> {
  const parStatut: Record<StatutProjet, number> = {
    SOUMIS: 0,
    EN_EVALUATION: 0,
    ACCEPTE: 0,
    REFUSE: 0,
  };
  for (const projet of projets) parStatut[projet.statut] += 1;
  const recents = [...projets].sort(parDateDesc).slice(0, 3).map(enResume);
  return attendre({ parStatut, recents });
}

export async function getProjetMock(id: number): Promise<ProjetDetail> {
  const projet = projets.find((p) => p.id === id);
  if (!projet) throw new ApiError(404, "Projet introuvable");
  return attendre(projet);
}

export async function creerProjetMock(request: CreerProjetRequest): Promise<ProjetDetail> {
  const maintenant = new Date().toISOString();
  const projet: ProjetDetail = {
    id: prochainId++,
    titre: request.titre,
    description: request.description,
    objectif: request.objectif?.trim() ? request.objectif : null,
    statut: "SOUMIS",
    perimetre: request.perimetre.trim() || null,
    perimetreStructure: request.perimetreStructure,
    dateSoumission: maintenant,
    dateMiseAJour: maintenant,
    decisions: [],
  };
  projets = [projet, ...projets];
  return attendre(projet);
}
