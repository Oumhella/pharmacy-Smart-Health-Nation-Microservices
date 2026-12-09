/** Indicateurs et rapports (page commune aux espaces). */
import { useState } from "react";
import {
  GRAVITES,
  GRAVITE_LIBELLE,
  MINUTE,
  TYPES_INCIDENT,
  TYPE_LIBELLE,
  dureeLisible,
  nomEtablissement
} from "../domain";
import { PageHead, StatCard } from "../layout";
import { useStore } from "../store";
import { Badge, Button, Card, Icon, Select, Text } from "../ui";

/* ================================================================== */
/* Indicateurs (loi 05-20)                                              */
/* ================================================================== */

export function Indicateurs() {
  const s = useStore();
  const [jours, setJours] = useState("30");
  const depuis = Date.now() - Number(jours) * 1440 * MINUTE;
  // Un RSSI ne reçoit que les chiffres de son établissement actif (filtrage fait par le serveur).
  const rssi = s.espace === "RSSI";
  const etab = s.compte?.etablissement_actif ?? null;
  const inc = s.incidents.filter((i) => new Date(i.date_declaration).getTime() >= depuis && (!rssi || i.etablissement_id === etab));
  const qualifies = inc.filter((i) => i.date_qualification);
  const dansDelai = qualifies.filter((i) => i.date_qualification! <= i.echeance_qualification);
  const delaiMoyen = qualifies.length
    ? qualifies.reduce((t, i) => t + new Date(i.date_qualification!).getTime() - new Date(i.date_declaration).getTime(), 0) / qualifies.length
    : 0;
  const recos = s.recommandations.filter((r) => inc.some((i) => i.numero === r.incident_numero));
  const confirmees = recos.filter((r) => r.statut === "CONFIRMEE");
  const pct = (a: number, b: number) => (b ? `${Math.round((a / b) * 1000) / 10} %` : "—");
  const parType = TYPES_INCIDENT.map((t) => ({ t, n: inc.filter((i) => i.type === t).length })).filter((x) => x.n);
  const parEtab = Object.entries(inc.reduce<Record<string, number>>((a, i) => ({ ...a, [nomEtablissement(i.etablissement_id)]: (a[nomEtablissement(i.etablissement_id)] ?? 0) + 1 }), {})).sort((a, b) => b[1] - a[1]);
  const parGravite = GRAVITES.map((g) => ({ g, n: inc.filter((i) => i.gravite === g).length }));
  const max = Math.max(1, ...parType.map((x) => x.n), ...parEtab.map((x) => x[1]), ...parGravite.map((x) => x.n));
  return (
    <>
      <PageHead
        eyebrow={rssi ? `LOI 05-20 · ${nomEtablissement(etab).toUpperCase()}` : "LOI 05-20 · PILOTAGE"}
        title={rssi ? "Indicateurs de mon établissement" : "Indicateurs et rapports"}
        subtitle={
          rssi
            ? "Incidents de votre établissement actif uniquement ; les chiffres nationaux sont réservés au CERT."
            : "Calculés par S3 à partir des incidents ; aucune donnée médicale."
        }
        action={
          rssi ? undefined : (
            <Button icon="download" onClick={() => void s.exporterRapport()}>
              Exporter le rapport (PDF)
            </Button>
          )
        }
      />
      <div className="period-bar">
        <Select
          label="Période"
          value={jours}
          options={[
            { value: "7", label: "7 derniers jours" },
            { value: "30", label: "30 derniers jours" },
            { value: "90", label: "90 derniers jours" },
          ]}
          onChange={setJours}
        />
        <Badge tone="neutral" icon="lock">
          {rssi
            ? `Périmètre : ${nomEtablissement(etab)} (claim etablissement_actif)`
            : "Lecture : ANALYSTE_CERT, SUPER_ADMIN ; un RSSI ne voit que son établissement"}
        </Badge>
      </div>
      <div className="stats-grid four">
        <StatCard label="Respect du délai de qualification" value={pct(dansDelai.length, qualifies.length)} note="Objectif ≥ 95 % (4 h / 30 min)" tone={qualifies.length && dansDelai.length / qualifies.length >= 0.95 ? "safe" : "warn"} />
        <StatCard label="Incidents déclarés ou détectés" value={String(inc.length)} note={`${inc.filter((i) => i.gravite === "CRITIQUE").length} critiques · ${inc.filter((i) => i.statut === "FAUSSE_ALERTE").length} fausses alertes`} />
        <StatCard label="Délai moyen de qualification" value={dureeLisible(delaiMoyen)} note={`${qualifies.length} incidents qualifiés`} />
        <StatCard label="Recommandations confirmées" value={pct(confirmees.length, recos.filter((r) => r.statut !== "ANNULEE").length)} note={`${recos.filter((r) => r.statut === "BLOQUEE").length} bloquée(s)`} />
      </div>
      <div className="report-grid">
        <Card>
          <h2 className="section-title">Incidents par type</h2>
          {parType.map(({ t, n }) => (
            <div className="hbar" key={t}>
              <span>{TYPE_LIBELLE[t]}</span>
              <i><b style={{ width: `${(n / max) * 100}%` }} /></i>
              <strong>{n}</strong>
            </div>
          ))}
        </Card>
        <Card>
          <h2 className="section-title">Incidents par gravité</h2>
          {parGravite.map(({ g, n }) => (
            <div className="hbar" key={g}>
              <span>{GRAVITE_LIBELLE[g]}</span>
              <i><b style={{ width: `${(n / max) * 100}%` }} /></i>
              <strong>{n}</strong>
            </div>
          ))}
        </Card>
        {!rssi && (
          <Card>
            <h2 className="section-title">Incidents par établissement</h2>
            {parEtab.map(([nom, n]) => (
              <div className="hbar" key={nom}>
                <span>{nom}</span>
                <i><b style={{ width: `${(n / max) * 100}%` }} /></i>
                <strong>{n}</strong>
              </div>
            ))}
          </Card>
        )}
        {inc.length === 0 && (
          <div className="empty-state">
            <Icon name="chart" size={30} />
            <Text className="strong">Aucun incident sur la période</Text>
          </div>
        )}
        <Card>
          <h2 className="section-title">Obligations légales</h2>
          <div className="meta-grid">
            <div><Text>Avis CNDP (loi 09-08)</Text><strong>{inc.filter((i) => i.cloture?.notification_cndp).length}</strong></div>
            <div><Text>Signalements maCERT national</Text><strong>{inc.filter((i) => i.cloture?.signalement_macert_national).length}</strong></div>
            <div><Text>Notifications M2 vers S2</Text><strong>{inc.filter((i) => i.notification_m2.statut !== "NON_APPLICABLE").length}</strong></div>
            <div><Text>Enquêtes M4</Text><strong>{inc.reduce((t, i) => t + i.audits.length, 0)}</strong></div>
          </div>
        </Card>
      </div>
    </>
  );
}
