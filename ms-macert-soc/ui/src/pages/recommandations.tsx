/** Recommandations : vue du destinataire (référent ou RSSI) et suivi par l'analyste. */
import { useState } from "react";
import type { Recommandation } from "../api";
import {
  STATUTS_RECOMMANDATION,
  STATUT_RECO_LIBELLE,
  STATUT_RECO_TON,
  dateCourte,
  nomEtablissement,
  type StatutRecommandation
} from "../domain";
import { PageHead } from "../layout";
import { useStore } from "../store";
import { Badge, Button, Card, Deadline, Field, Icon, Pagination, SeverityBadge, Status, Text, rowProps, usePagination } from "../ui";
import { TAILLE_PAGE } from "../api";

export const enRetard = (r: Recommandation) => r.statut === "A_FAIRE" && new Date(r.echeance).getTime() < Date.now();

export const destinataire = (r: Recommandation) =>
  r.destinataire_type === "GROUPE" ? `${r.groupe} · ${r.service}` : nomEtablissement(r.etablissement_id);

/** Liste vue par le destinataire : contexte minimal uniquement (§12.2). */
export function ListeRecommandations({ recos }: { recos: Recommandation[] }) {
  const s = useStore();
  const [statut, setStatut] = useState<StatutRecommandation | "">("A_FAIRE");
  const liste = recos
    .filter((r) => !statut || r.statut === statut)
    .sort((a, b) => a.echeance.localeCompare(b.echeance));
  return (
    <>
      <div className="tabs" role="tablist">
        {(["A_FAIRE", "BLOQUEE", "CONFIRMEE", "ANNULEE", ""] as const).map((st) => (
          <button type="button" role="tab" aria-selected={statut === st} className={statut === st ? "active" : ""} key={st || "toutes"} onClick={() => setStatut(st)}>
            {st ? STATUT_RECO_LIBELLE[st] : "Toutes"} <b>{recos.filter((r) => !st || r.statut === st).length}</b>
          </button>
        ))}
      </div>
      {liste.length === 0 && (
        <Card>
          <div className="empty-state">
            <Icon name="check" size={30} />
            <Text className="strong">Rien à traiter</Text>
            <Text className="muted">Aucune recommandation dans cet état.</Text>
          </div>
        </Card>
      )}
      <div className="recommend-list">
        {liste.map((r) => (
          <Card className="referent-row" key={r.id}>
            <div className={`priority-line ${enRetard(r) ? "p0" : r.statut === "A_FAIRE" ? "p1" : "p2"}`} />
            <div>
              <Status tone={enRetard(r) ? "red" : STATUT_RECO_TON[r.statut]}>{enRetard(r) ? "En retard" : STATUT_RECO_LIBELLE[r.statut]}</Status>
              <Text className="rec-id">{r.incident_numero}</Text>
            </div>
            <SeverityBadge level={r.gravite} />
            <div className="rec-action">
              <Text className="label">ACTION DEMANDÉE</Text>
              <Text className="strong">{r.action}</Text>
            </div>
            <div>
              <Text className="label">ÉCHÉANCE</Text>
              {r.statut === "A_FAIRE" ? <Deadline echeance={r.echeance} /> : <Text className="strong">{dateCourte(r.echeance)}</Text>}
            </div>
            <Button variant="secondary" onClick={() => s.ouvrirReco(r.id)}>
              Voir l’action
            </Button>
          </Card>
        ))}
      </div>
    </>
  );
}

export function MesRecommandationsReferent() {
  const s = useStore();
  const ref = s.referent;
  return (
    <>
      <PageHead
        eyebrow={ref ? `${ref.groupe} · ${ref.service.toUpperCase()}` : "RÉFÉRENT"}
        title="Mes recommandations"
        subtitle="Actions adressées à votre service par le CERT, triées par échéance."
      />
      <div className="notice notice-blue">
        <Icon name="shield" />
        <Text>
          Vous ne voyez que le contexte minimal nécessaire (numéro, gravité, action, échéance), pas le reste de
          l’incident. Votre suppléant voit les mêmes actions.
        </Text>
      </div>
      <ListeRecommandations recos={s.recommandations.filter((r) => r.destinataire_type === "GROUPE" && r.service === ref?.service)} />
    </>
  );
}

export function RecommandationDetail() {
  const s = useStore();
  const r = s.recommandations.find((x) => x.id === s.recoId) ?? s.recommandations[0];
  const [commentaire, setCommentaire] = useState("");
  const [tente, setTente] = useState(false);
  const autorise =
    (s.espace === "REFERENT" && r.destinataire_type === "GROUPE" && r.service === s.referent?.service) ||
    (s.espace === "RSSI" && r.destinataire_type === "ETABLISSEMENT" && r.etablissement_id === s.compte?.etablissement_actif);
  const agir = async (statut: "CONFIRMEE" | "BLOQUEE") => {
    setTente(true);
    if (!commentaire.trim()) {
      s.toast("Le commentaire est obligatoire.", "error");
      return;
    }
    if (!(await s.confirmerReco(r.id, statut, commentaire.trim()))) return;
    setCommentaire("");
    setTente(false);
  };
  if (!autorise)
    return (
      <Card>
        <div className="empty-state">
          <Icon name="lock" size={30} />
          <Text className="strong">404 · RECOMMANDATION_INCONNUE</Text>
          <Text className="muted">Cette recommandation n’est pas adressée à votre service ou établissement.</Text>
        </div>
      </Card>
    );
  return (
    <>
      <PageHead
        retour={{ label: s.espace === "RSSI" ? "Recommandations reçues" : "Mes recommandations", page: "mes-recommandations" }}
        eyebrow={`${r.id} · ${r.incident_numero}`}
        title={r.action}
        subtitle={`Demandée par maCERT-Santé (${r.cree_par}) le ${dateCourte(r.cree_le)}`}
      />
      <div className="rec-detail">
        <Card>
          <div className="section-head">
            <div>
              <Badge tone={r.destinataire_type === "GROUPE" ? (r.groupe ?? "g1").toLowerCase() : "rssi"}>{destinataire(r)}</Badge>
              <Text className="rec-detail-title">{r.action}</Text>
            </div>
            {r.statut === "A_FAIRE" ? <Deadline echeance={r.echeance} prefixe="Échéance : " /> : <Status tone={STATUT_RECO_TON[r.statut]}>{STATUT_RECO_LIBELLE[r.statut]}</Status>}
          </div>
          <div className="minimal-context">
            <Text className="label">CONTEXTE MINIMAL</Text>
            <Text>{r.contexte} Ne recherchez ni ne transmettez aucune donnée médicale.</Text>
          </div>
          <dl>
            <div><dt>Incident</dt><dd>{r.incident_numero}</dd></div>
            <div><dt>Gravité</dt><dd><SeverityBadge level={r.gravite} /></dd></div>
            <div><dt>Échéance</dt><dd>{dateCourte(r.echeance)}</dd></div>
            {r.confirme_par && <div><dt>Dernière réponse</dt><dd>{r.confirme_par} · {dateCourte(r.confirme_le!)}</dd></div>}
            {r.commentaire && <div><dt>Commentaire</dt><dd>{r.commentaire}</dd></div>}
          </dl>
        </Card>
        <Card>
          {r.statut === "CONFIRMEE" || r.statut === "ANNULEE" ? (
            <div className="empty-state">
              <Icon name={r.statut === "CONFIRMEE" ? "check" : "x"} size={30} />
              <Text className="strong">{r.statut === "CONFIRMEE" ? "Correction confirmée" : "Recommandation annulée par l’analyste"}</Text>
              <Text className="muted">{r.statut === "ANNULEE" ? "Elle ne peut plus être confirmée." : "Aucune autre action n’est attendue."}</Text>
            </div>
          ) : (
            <>
              <h2 className="section-title">{r.statut === "BLOQUEE" ? "Le blocage est levé ?" : "Confirmer la correction"}</h2>
              <Text className="muted">Le CERT ne corrige jamais lui-même. Votre commentaire est obligatoire et sera ajouté à la chronologie de l’incident.</Text>
              <Field label="Commentaire *" placeholder="Ce qui a été fait, quand, par qui — ou ce qui bloque." value={commentaire} onChange={setCommentaire} multiline maxLength={1000} error={tente && !commentaire.trim() ? "Le commentaire est obligatoire." : undefined} />
              <div className="form-actions">
                {r.statut !== "BLOQUEE" && (
                  <Button variant="secondary" onClick={() => agir("BLOQUEE")}>
                    Signaler un blocage
                  </Button>
                )}
                <Button icon="check" onClick={() => agir("CONFIRMEE")}>
                  Confirmer la correction
                </Button>
              </div>
            </>
          )}
        </Card>
      </div>
    </>
  );
}

/** Suivi transversal par l'analyste : retards et blocages. */
export function SuiviRecommandations() {
  const s = useStore();
  const [filtre, setFiltre] = useState<"retard" | "BLOQUEE" | StatutRecommandation | "">("retard");
  const liste = s.recommandations
    .filter((r) => (filtre === "retard" ? enRetard(r) : !filtre || r.statut === filtre))
    .sort((a, b) => a.echeance.localeCompare(b.echeance));
  const pager = usePagination(liste, TAILLE_PAGE);
  return (
    <>
      <PageHead title="Suivi des recommandations" subtitle="Toutes les actions demandées aux services et aux établissements." />
      <div className="tabs" role="tablist">
        <button type="button" role="tab" aria-selected={filtre === "retard"} className={filtre === "retard" ? "active" : ""} onClick={() => setFiltre("retard")}>
          En retard <b>{s.recommandations.filter(enRetard).length}</b>
        </button>
        {STATUTS_RECOMMANDATION.map((st) => (
          <button type="button" role="tab" aria-selected={filtre === st} className={filtre === st ? "active" : ""} key={st} onClick={() => setFiltre(st)}>
            {STATUT_RECO_LIBELLE[st]} <b>{s.recommandations.filter((r) => r.statut === st).length}</b>
          </button>
        ))}
        <button type="button" role="tab" aria-selected={filtre === ""} className={filtre === "" ? "active" : ""} onClick={() => setFiltre("")}>
          Toutes
        </button>
      </div>
      <Card className="flush">
        {liste.length === 0 ? (
          <div className="empty-state">
            <Icon name="check" size={30} />
            <Text className="strong">Aucune recommandation</Text>
          </div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Recommandation</th>
                  <th>Incident</th>
                  <th>Destinataire</th>
                  <th>Échéance</th>
                  <th>Statut</th>
                  <th>Dernier commentaire</th>
                </tr>
              </thead>
              <tbody>
                {pager.items.map((r) => (
                  <tr key={r.id} {...rowProps(() => s.ouvrirIncident(r.incident_numero, "Recommandations"))}>
                    <td><strong>{r.action}</strong><small>{r.id}</small></td>
                    <td>{r.incident_numero}</td>
                    <td><Badge tone={r.destinataire_type === "GROUPE" ? (r.groupe ?? "").toLowerCase() : "rssi"}>{destinataire(r)}</Badge></td>
                    <td>{r.statut === "A_FAIRE" ? <Deadline echeance={r.echeance} /> : dateCourte(r.echeance)}</td>
                    <td><Status tone={enRetard(r) ? "red" : STATUT_RECO_TON[r.statut]}>{enRetard(r) ? "En retard" : STATUT_RECO_LIBELLE[r.statut]}</Status></td>
                    <td className="muted">{r.commentaire ?? "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination pager={pager} libelle="recommandations" />
          </div>
        )}
      </Card>
    </>
  );
}
