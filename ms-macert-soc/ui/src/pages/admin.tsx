/** Espace d’administration (rôle SUPER_ADMIN) : référents, sources, supervision M2. */
import { useState } from "react";
import { libelleIa } from "../data";
import { DECISION_S2_LIBELLE,
  M2_PLANNING_S,
  STATUT_M2_LIBELLE,
  GROUPES,
  GROUPE_LIBELLE,
  SERVICES_DESTINATAIRES,
  SOURCES,
  dateCourte,
  nomEtablissement,
  type Groupe} from "../domain";
import { PageHead, StatCard } from "../layout";
import { useStore } from "../store";
import { Badge, Button, Card, Field, Icon, Select, SeverityBadge, Status, Text } from "../ui";

export function Referents() {
  const s = useStore();
  const [uid, setUid] = useState("");
  const [nom, setNom] = useState("");
  const [groupe, setGroupe] = useState<Groupe>("G1");
  const services = SERVICES_DESTINATAIRES.filter((x) => x.groupe === groupe);
  const [service, setService] = useState(services[0].service);
  const [suppleant, setSuppleant] = useState(false);
  const [tente, setTente] = useState(false);
  const sansReferent = SERVICES_DESTINATAIRES.filter((x) => !s.referents.some((r) => r.service === x.service && !r.suppleant));
  const ajouter = async () => {
    setTente(true);
    if (!/^\d+$/.test(uid) || !nom.trim()) return;
    if (!(await s.ajouterReferent({ uid, nom: nom.trim(), groupe, service, suppleant }))) return;
    setUid("");
    setNom("");
    setTente(false);
  };
  return (
    <>
      <PageHead title="Référents des services" subtitle="Comptes G1 qui reçoivent et confirment les recommandations de leur service. Toute modification est tracée." />
      {sansReferent.length > 0 && (
        <div className="notice notice-amber">
          <Icon name="alert" />
          <div>
            <Text className="notice-title">{sansReferent.length} service(s) sans référent titulaire</Text>
            <Text>{sansReferent.map((x) => `${x.groupe} · ${x.service}`).join(", ")}. Enregistrez le référent du groupe sur ce service (ou demandez au groupe d’en désigner un).</Text>
          </div>
        </div>
      )}
      <div className="admin-grid">
        <Card className="flush">
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Groupe</th>
                  <th>Service</th>
                  <th>Référent</th>
                  <th>uid G1</th>
                  <th>Rôle</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {[...s.referents]
                  .sort((a, b) => a.service.localeCompare(b.service) || Number(a.suppleant) - Number(b.suppleant))
                  .map((r) => (
                    <tr key={r.uid}>
                      <td><Badge tone={r.groupe.toLowerCase()}>{r.groupe}</Badge></td>
                      <td><strong>{r.service}</strong></td>
                      <td>{r.nom}</td>
                      <td><code>{r.uid}</code></td>
                      <td>{r.suppleant ? <Status tone="gray">Suppléant</Status> : <Status tone="green">Titulaire</Status>}</td>
                      <td>
                        <button type="button" className="icon-link" aria-label={`Retirer ${r.nom}`} onClick={() => s.supprimerReferent(r.uid)}>
                          <Icon name="trash" size={16} />
                        </button>
                      </td>
                    </tr>
                  ))}
              </tbody>
            </table>
          </div>
        </Card>
        <Card>
          <h2 className="section-title">Enregistrer un référent</h2>
          <Text className="muted">Le référent se connecte avec son compte G1 habituel, quel que soit son rôle.</Text>
          <Field label="uid G1 *" value={uid} onChange={setUid} placeholder="Ex. 2047" error={tente && !/^\d+$/.test(uid) ? "uid numérique obligatoire." : undefined} />
          <Field label="Nom *" value={nom} onChange={setNom} placeholder="Prénom Nom" error={tente && !nom.trim() ? "Nom obligatoire." : undefined} />
          <Select
            label="Groupe"
            value={groupe}
            options={GROUPES.map((g) => ({ value: g, label: GROUPE_LIBELLE[g] }))}
            onChange={(g) => {
              setGroupe(g as Groupe);
              setService(SERVICES_DESTINATAIRES.find((x) => x.groupe === g)!.service);
            }}
          />
          <Select label="Service" value={service} options={services.map((x) => ({ value: x.service, label: x.service }))} onChange={setService} />
          <label className="demo-toggle">
            <input type="checkbox" checked={suppleant} onChange={(e) => setSuppleant(e.target.checked)} /> Suppléant
          </label>
          <Button icon="plus" onClick={ajouter}>
            Enregistrer
          </Button>
        </Card>
      </div>
    </>
  );
}

export function Sources() {
  const s = useStore();
  return (
    <>
      <PageHead title="Sources autorisées" subtitle="Services autorisés à envoyer des alertes à la porte commune. Désactiver une source = ses alertes sont refusées (403)." />
      <Card className="flush">
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Groupe</th>
                <th>Service</th>
                <th>Types autorisés</th>
                <th>Dernière alerte</th>
                <th>État</th>
                <th>Activation</th>
              </tr>
            </thead>
            <tbody>
              {s.sources.map((x) => (
                <tr key={x.service}>
                  <td><Badge tone={x.groupe.toLowerCase()}>{x.groupe}</Badge></td>
                  <td><strong>{x.service}</strong></td>
                  <td>
                    <div className="chip-row">
                      {SOURCES[x.service].types.map((t) => (
                        <code key={t}>{t}</code>
                      ))}
                    </div>
                  </td>
                  <td>{x.derniere_alerte ? dateCourte(x.derniere_alerte) : "Jamais"}</td>
                  <td><Status tone={x.active ? "green" : "gray"}>{x.active ? "Active" : "Inactive"}</Status></td>
                  <td>
                    <button
                      type="button"
                      role="switch"
                      aria-checked={x.active}
                      aria-label={`Activer ${x.service}`}
                      className={`toggle ${x.active ? "on" : ""}`}
                      onClick={() => {
                        s.basculerSource(x.service);
                        s.toast(`${x.service} ${x.active ? "désactivée" : "activée"}.`);
                      }}
                    >
                      <i />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </>
  );
}

/* ================================================================== */
/* Supervision M2 (lecture seule : SUPER_ADMIN peut lire, pas relancer) */
/* ================================================================== */

const TON_M2 = { EN_ATTENTE: "amber", ENVOYE: "blue", ACQUITTE: "green", ECHEC: "red", NON_APPLICABLE: "gray" } as const;

export function SupervisionM2() {
  const s = useStore();
  const liste = s.incidents
    .filter((i) => i.notification_m2.statut !== "NON_APPLICABLE")
    .sort((a, b) => b.date_declaration.localeCompare(a.date_declaration));
  const nb = (st: string) => liste.filter((i) => i.notification_m2.statut === st).length;
  return (
    <>
      <PageHead
        eyebrow="S3 → S2 · ms-certification-dm-ia"
        title="Supervision des notifications M2"
        subtitle="Signalements d’IA défaillantes envoyés au comité de certification (S2). Lecture seule : seul un analyste peut relancer un envoi en échec."
      />
      <div className="stats-grid four">
        <StatCard label="Notifications M2" value={String(liste.length)} note="INCIDENT_IA, gravité GRAVE ou CRITIQUE, IA certifiée" icon="send" />
        <StatCard label="Accusé de réception" value={String(nb("ACQUITTE"))} note="Référence S2 reçue" tone="safe" />
        <StatCard label="En cours" value={String(nb("EN_ATTENTE") + nb("ENVOYE"))} note={`${M2_PLANNING_S.length} tentatives au maximum`} tone="warn" />
        <StatCard label="En échec" value={String(nb("ECHEC"))} note="À relancer par un analyste" tone={nb("ECHEC") ? "danger" : undefined} />
      </div>
      <Card className="flush">
        {liste.length === 0 ? (
          <div className="empty-state">
            <Icon name="send" size={30} />
            <Text className="strong">Aucune notification M2</Text>
          </div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Incident</th>
                  <th>IA · certificat</th>
                  <th>Gravité</th>
                  <th>Statut M2</th>
                  <th>Tentatives</th>
                  <th>Référence S2</th>
                  <th>Dernière décision de S2</th>
                </tr>
              </thead>
              <tbody>
                {liste.map((i) => {
                  const d = i.decisions_s2[i.decisions_s2.length - 1];
                  return (
                    <tr key={i.numero}>
                      <td><strong>{i.numero}</strong><small>{nomEtablissement(i.etablissement_id)}</small></td>
                      <td>{libelleIa(i.ia_id ?? "", s.modeReel)}<small>{i.certificat_id}</small></td>
                      <td><SeverityBadge level={i.gravite} /></td>
                      <td><Status tone={TON_M2[i.notification_m2.statut]}>{STATUT_M2_LIBELLE[i.notification_m2.statut]}</Status></td>
                      <td>{i.notification_m2.tentatives} / {M2_PLANNING_S.length}{i.notification_m2.derniere_tentative && <small>{dateCourte(i.notification_m2.derniere_tentative)}</small>}</td>
                      <td>{i.notification_m2.reference_s2 ? <code>{i.notification_m2.reference_s2}</code> : <span className="muted">—</span>}</td>
                      <td>{d ? <>{DECISION_S2_LIBELLE[d.decision]}<small>{dateCourte(d.date_decision)}</small></> : <span className="muted">En attente</span>}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </>
  );
}
