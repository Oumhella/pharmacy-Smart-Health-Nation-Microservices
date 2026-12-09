/** Coque de l'application, navigation par espace et composants de page partagés. */
import { useState, type ReactNode } from "react";
import type { EntreeHistorique, Incident } from "./api";
import { COMPTES } from "./data";
import {
  ESPACE_LIBELLE,
  GRAVITES,
  GRAVITE_LIBELLE,
  STATUTS_INCIDENT,
  STATUT_LIBELLE,
  STATUT_TON,
  TYPE_LIBELLE,
  dateCourte,
  dureeLisible,
  nomEtablissement,
  type Espace,
} from "./domain";
import { useStore } from "./store";
import { Badge, Deadline, Icon, Pagination, SeverityBadge, Status, Text, rowProps, useMaintenant, usePagination, type IconName } from "./ui";
import { TAILLE_PAGE } from "./api";

export function Logo({ compact = false }: { compact?: boolean }) {
  return (
    <div className="logo">
      <div className="logo-mark">
        <Icon name="shield" size={compact ? 20 : 26} />
        <span>+</span>
      </div>
      {!compact && (
        <div>
          <Text className="logo-name">maCERT-Santé</Text>
          <Text className="logo-sub">& SOC · S3</Text>
        </div>
      )}
    </div>
  );
}

const NAV: Record<Espace, { label: string; icon: IconName; page: string }[]> = {
  RSSI: [
    { label: "Accueil", icon: "grid", page: "rssi-home" },
    { label: "Déclarer un incident", icon: "plus", page: "declarer" },
    { label: "Mes incidents", icon: "list", page: "mes-incidents" },
    { label: "Recommandations reçues", icon: "check", page: "mes-recommandations" },
    { label: "Indicateurs de l’établissement", icon: "chart", page: "indicateurs" },
  ],
  ANALYSTE: [
    { label: "Tableau de bord SOC", icon: "grid", page: "soc" },
    { label: "File des incidents", icon: "list", page: "file" },
    { label: "Alertes entrantes", icon: "alert", page: "alertes" },
    { label: "Suivi des recommandations", icon: "check", page: "suivi-recos" },
    { label: "Indicateurs & rapports", icon: "chart", page: "indicateurs" },
  ],
  REFERENT: [{ label: "Mes recommandations", icon: "list", page: "mes-recommandations" }],
  ADMIN: [
    { label: "Référents", icon: "users", page: "referents" },
    { label: "Sources autorisées", icon: "server", page: "sources" },
    { label: "Supervision M2", icon: "send", page: "supervision-m2" },
    { label: "Indicateurs & rapports", icon: "chart", page: "indicateurs" },
  ],
};

/** Notifications calculées côté front à partir des listes (aucun endpoint dédié). */
function useNotifications() {
  const s = useStore();
  const maintenant = useMaintenant(15000);
  const out: { id: string; titre: string; detail: string; ouvrir: () => void }[] = [];
  if (s.espace === "ANALYSTE") {
    s.incidents
      .filter((i) => i.statut === "DECLARE" && new Date(i.echeance_qualification).getTime() - maintenant < 60 * 60000)
      .forEach((i) =>
        out.push({ id: i.numero, titre: `${GRAVITE_LIBELLE[i.gravite]} à qualifier`, detail: `${i.numero} · ${TYPE_LIBELLE[i.type]}`, ouvrir: () => s.ouvrirIncident(i.numero) }),
      );
    s.recommandations
      .filter((r) => r.statut === "BLOQUEE" || (r.statut === "A_FAIRE" && new Date(r.echeance).getTime() < maintenant))
      .forEach((r) =>
        out.push({
          id: r.id,
          titre: r.statut === "BLOQUEE" ? "Recommandation bloquée" : "Recommandation en retard",
          detail: `${r.incident_numero} · ${r.service ?? nomEtablissement(r.etablissement_id)}`,
          ouvrir: () => s.ouvrirIncident(r.incident_numero, "Recommandations"),
        }),
      );
    s.incidents
      .filter((i) => i.notification_m2.statut === "ECHEC")
      .forEach((i) => out.push({ id: `m2-${i.numero}`, titre: "Notification M2 en échec", detail: i.numero, ouvrir: () => s.ouvrirIncident(i.numero, "Notification M2") }));
  }
  if (s.espace === "RSSI" || s.espace === "REFERENT") {
    s.recommandations
      .filter((r) =>
        r.statut === "A_FAIRE" &&
        (s.espace === "RSSI"
          ? r.destinataire_type === "ETABLISSEMENT" && r.etablissement_id === s.compte?.etablissement_actif
          : r.service === s.referent?.service),
      )
      .forEach((r) => out.push({ id: r.id, titre: "Action demandée par le CERT", detail: `${r.incident_numero} · échéance ${dateCourte(r.echeance)}`, ouvrir: () => s.ouvrirReco(r.id) }));
  }
  if (s.espace === "ADMIN") {
    s.sources
      .filter((x) => !x.active)
      .forEach((x) => out.push({ id: x.service, titre: "Source désactivée", detail: `${x.service} : ses alertes sont refusées (403)`, ouvrir: () => s.aller("sources") }));
  }
  return out;
}

export function Shell({ children }: { children: ReactNode }) {
  const s = useStore();
  const [ouvert, setOuvert] = useState(false);
  const notifications = useNotifications();
  const compte = s.compte!;
  return (
    <div className="app-shell">
      <aside className="sidebar">
        <Logo />
        <nav aria-label="Navigation principale">
          <Text className="nav-caption">{ESPACE_LIBELLE[s.espace].toUpperCase()}</Text>
          {NAV[s.espace].map((item) => (
            <button
              type="button"
              key={item.page}
              className={`nav-item ${s.page === item.page ? "active" : ""}`}
              aria-current={s.page === item.page ? "page" : undefined}
              onClick={() => s.aller(item.page)}
            >
              <Icon name={item.icon} />
              <span>{item.label}</span>
            </button>
          ))}
        </nav>
        <div className="sidebar-foot">
          <div className="privacy-mini">
            <Icon name="lock" size={15} />
            <span>Aucune donnée médicale stockée</span>
          </div>
          <button type="button" className="nav-item" onClick={() => s.connecter(null)}>
            <Icon name="logout" />
            <span>Se déconnecter</span>
          </button>
        </div>
      </aside>
      <main className="main">
        <header className="topbar">
          <div className="environment">
            <span className="live-dot" />
            Centre opérationnel national
          </div>
          <div className="top-actions">
            {!s.modeReel && (
              <>
                <label className="role-switch">
                  <span>Démo : compte</span>
                  <select
                    value={compte.uid}
                    onChange={(e) => s.connecter(COMPTES.find((c) => c.uid === e.target.value)!)}
                  >
                    {COMPTES.map((c) => (
                      <option value={c.uid} key={c.uid}>
                        {c.nom} · {c.fonction}
                      </option>
                    ))}
                  </select>
                </label>
              </>
            )}
            {s.espaces.length > 1 && (
              <label className="role-switch">
                <span>Espace</span>
                <select value={s.espace} onChange={(e) => s.changerEspace(e.target.value as Espace)}>
                  {s.espaces.map((e) => (
                    <option value={e} key={e}>
                      {ESPACE_LIBELLE[e]}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <button
              type="button"
              className="icon-btn"
              aria-label={`Notifications (${notifications.length})`}
              aria-expanded={ouvert}
              onClick={() => setOuvert((o) => !o)}
            >
              <Icon name="bell" />
              {notifications.length > 0 && <span className="notification-count">{notifications.length}</span>}
            </button>
            <div className="user-chip">
              <div className="avatar">
                {compte.nom
                  .split(" ")
                  .map((n) => n[0])
                  .join("")
                  .slice(0, 2)}
              </div>
              <div className="user-meta">
                <Text>{compte.nom}</Text>
                <Text>
                  {compte.fonction}
                  {compte.etablissement_actif ? ` · ${nomEtablissement(compte.etablissement_actif)}` : ""}
                </Text>
              </div>
            </div>
          </div>
          {ouvert && (
            <div className="notification-panel">
              <div className="notification-head">
                <strong>Notifications</strong>
                <button type="button" aria-label="Fermer" onClick={() => setOuvert(false)}>
                  <Icon name="x" size={16} />
                </button>
              </div>
              {notifications.length === 0 && <div className="empty-small">Rien à signaler.</div>}
              {notifications.map((n) => (
                <button
                  type="button"
                  className="notification-item"
                  key={n.id}
                  onClick={() => {
                    setOuvert(false);
                    n.ouvrir();
                  }}
                >
                  <span className="notification-icon">
                    <Icon name="alert" size={15} />
                  </span>
                  <span>
                    <strong>{n.titre}</strong>
                    <small>{n.detail}</small>
                  </span>
                  <Icon name="chevron" size={14} />
                </button>
              ))}
            </div>
          )}
        </header>
        <div className="content">{children}</div>
      </main>
    </div>
  );
}

export function PageHead({
  eyebrow,
  title,
  subtitle,
  action,
  retour,
}: {
  eyebrow?: string;
  title: string;
  subtitle?: string;
  action?: ReactNode;
  retour?: { label: string; page: string };
}) {
  const s = useStore();
  return (
    <div className="page-head">
      <div>
        {retour && (
          <button type="button" className="back-link" onClick={() => s.aller(retour.page)}>
            <Icon name="chevron" size={14} /> {retour.label}
          </button>
        )}
        {eyebrow && <Text className="eyebrow">{eyebrow}</Text>}
        <h1 className="page-title">{title}</h1>
        {subtitle && <Text className="page-subtitle">{subtitle}</Text>}
      </div>
      {action}
    </div>
  );
}

export function StatCard({
  label,
  value,
  note,
  tone,
  icon,
  onClick,
}: {
  label: string;
  value: string;
  note?: string;
  tone?: string;
  icon?: IconName;
  onClick?: () => void;
}) {
  const contenu = (
    <section className={`card stat-card ${tone ? `stat-${tone}` : ""}`}>
      <div className="stat-top">
        <Text>{label}</Text>
        {icon && (
          <div className="stat-icon">
            <Icon name={icon} />
          </div>
        )}
      </div>
      <Text className="stat-value">{value}</Text>
      {note && <Text className="stat-note">{note}</Text>}
    </section>
  );
  return onClick ? (
    <button type="button" className="stat-button" onClick={onClick}>
      {contenu}
    </button>
  ) : (
    <div className="stat-button static">{contenu}</div>
  );
}

/** Délai affiché dans les listes : compte à rebours si non qualifié, sinon durée réelle. */
export function DelaiIncident({ incident }: { incident: Incident }) {
  if (incident.statut === "DECLARE")
    return <Deadline echeance={incident.echeance_qualification} alerteMin={incident.gravite === "CRITIQUE" ? 15 : 60} />;
  if (incident.date_qualification) {
    const d = new Date(incident.date_qualification).getTime() - new Date(incident.date_declaration).getTime();
    const horsDelai = new Date(incident.date_qualification) > new Date(incident.echeance_qualification);
    return horsDelai ? (
      <span className="deadline deadline-danger">
        <Icon name="clock" size={15} />
        Qualifié en {dureeLisible(d)} (hors délai)
      </span>
    ) : (
      <Deadline fige={`Qualifié en ${dureeLisible(d)}`} />
    );
  }
  return <span className="muted">—</span>;
}

export type FiltresIncidents = { q: string; gravite: string; statut: string };

export function Filters({
  valeur,
  onChange,
  avecStatut = true,
}: {
  valeur: FiltresIncidents;
  onChange: (f: FiltresIncidents) => void;
  avecStatut?: boolean;
}) {
  return (
    <div className="filters">
      <div className="search-box">
        <Icon name="search" />
        <input
          aria-label="Rechercher un incident"
          placeholder="Numéro, type, établissement, compte, cible…"
          value={valeur.q}
          onChange={(e) => onChange({ ...valeur, q: e.target.value })}
        />
      </div>
      <select
        className="filter-chip"
        aria-label="Filtrer par gravité"
        value={valeur.gravite}
        onChange={(e) => onChange({ ...valeur, gravite: e.target.value })}
      >
        <option value="">Toutes gravités</option>
        {GRAVITES.map((g) => (
          <option key={g} value={g}>
            {GRAVITE_LIBELLE[g]}
          </option>
        ))}
      </select>
      {avecStatut && (
        <select
          className="filter-chip"
          aria-label="Filtrer par statut"
          value={valeur.statut}
          onChange={(e) => onChange({ ...valeur, statut: e.target.value })}
        >
          <option value="">Tous statuts</option>
          {STATUTS_INCIDENT.map((st) => (
            <option key={st} value={st}>
              {STATUT_LIBELLE[st]}
            </option>
          ))}
        </select>
      )}
      <button type="button" className="filter-chip" onClick={() => onChange({ q: "", gravite: "", statut: "" })}>
        Réinitialiser
      </button>
    </div>
  );
}

export const filtrer = (incidents: Incident[], f: FiltresIncidents) =>
  incidents.filter(
    (i) =>
      (!f.q ||
        `${i.numero} ${TYPE_LIBELLE[i.type]} ${i.titre} ${nomEtablissement(i.etablissement_id)} ${i.compte_uid ?? ""} ${i.cible ?? ""}`
          .toLowerCase()
          .includes(f.q.toLowerCase())) &&
      (!f.gravite || i.gravite === f.gravite) &&
      (!f.statut || i.statut === f.statut),
  );

const RANG_GRAVITE = { CRITIQUE: 0, GRAVE: 1, MOYEN: 2, FAIBLE: 3 };
const RANG_STATUT = { DECLARE: 0, EN_TRAITEMENT: 1, QUALIFIE: 2, EN_ATTENTE_CONFIRMATION: 3, CLOS: 4, FAUSSE_ALERTE: 5 };

/** Tri « priorité » (GET /incidents?sort=priorite) : à qualifier d'abord, puis échéance, puis gravité. */
export const trierParPriorite = (incidents: Incident[]) =>
  [...incidents].sort(
    (a, b) =>
      RANG_STATUT[a.statut] - RANG_STATUT[b.statut] ||
      (a.statut === "DECLARE" ? a.echeance_qualification.localeCompare(b.echeance_qualification) : 0) ||
      RANG_GRAVITE[a.gravite] - RANG_GRAVITE[b.gravite] ||
      b.date_declaration.localeCompare(a.date_declaration),
  );

type Colonne = "numero" | "gravite" | "type" | "etablissement" | "statut";

export function IncidentTable({
  incidents,
  vue,
  onOpen,
}: {
  incidents: Incident[];
  vue: "rssi" | "analyste";
  onOpen: (numero: string) => void;
}) {
  const s = useStore();
  const [tri, setTri] = useState<{ col: Colonne | null; asc: boolean }>({ col: null, asc: true });
  const cle = (i: Incident, c: Colonne) =>
    c === "numero" ? i.numero : c === "gravite" ? String(RANG_GRAVITE[i.gravite]) : c === "type" ? TYPE_LIBELLE[i.type] : c === "etablissement" ? nomEtablissement(i.etablissement_id) : String(RANG_STATUT[i.statut]);
  const lignes = tri.col
    ? [...incidents].sort((a, b) => cle(a, tri.col!).localeCompare(cle(b, tri.col!)) * (tri.asc ? 1 : -1))
    : trierParPriorite(incidents);
  const pager = usePagination(lignes, TAILLE_PAGE);
  const entete = (c: Colonne, label: string) => (
    <th aria-sort={tri.col === c ? (tri.asc ? "ascending" : "descending") : "none"}>
      <button type="button" className="th-sort" onClick={() => setTri((t) => ({ col: c, asc: t.col === c ? !t.asc : true }))}>
        {label} {tri.col === c ? (tri.asc ? "↑" : "↓") : "↕"}
      </button>
    </th>
  );
  if (!lignes.length)
    return (
      <div className="empty-state">
        <Icon name="shield" size={30} />
        <Text className="strong">Aucun incident</Text>
        <Text className="muted">Aucun incident ne correspond à ces critères.</Text>
      </div>
    );
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr>
            {entete("numero", "Incident")}
            {entete("gravite", "Gravité")}
            {entete("type", "Type")}
            {vue === "analyste" && <th>Origine</th>}
            {entete("etablissement", "Établissement")}
            <th>Délai de qualification</th>
            {entete("statut", "Statut")}
            {vue === "analyste" && <th>Analyste</th>}
            <th />
          </tr>
        </thead>
        <tbody>
          {pager.items.map((i) => {
            const sources = [...new Set(s.evenements.filter((e) => e.incident_id === i.numero).map((e) => e.source))];
            return (
              <tr key={i.numero} {...rowProps(() => onOpen(i.numero))}>
                <td>
                  <strong>{i.numero}</strong>
                  <small>{dateCourte(i.date_declaration)}</small>
                </td>
                <td>
                  <SeverityBadge level={i.gravite} />
                </td>
                <td>{TYPE_LIBELLE[i.type]}</td>
                {vue === "analyste" && (
                  <td>
                    {i.origine === "DECLARATION" ? (
                      <Badge tone="rssi" icon="user">
                        Déclaration RSSI
                      </Badge>
                    ) : (
                      <Badge tone={`g${sources.length ? s.sources.find((x) => x.service === sources[0])?.groupe.slice(1) : 1}`} icon="server">
                        {sources[0]}
                        {sources.length > 1 ? ` + ${sources.length - 1}` : ""}
                      </Badge>
                    )}
                  </td>
                )}
                <td>{nomEtablissement(i.etablissement_id)}</td>
                <td>
                  <DelaiIncident incident={i} />
                </td>
                <td>
                  <Status tone={STATUT_TON[i.statut]}>{STATUT_LIBELLE[i.statut]}</Status>
                </td>
                {vue === "analyste" && <td>{i.analyste ?? <span className="muted">Non assigné</span>}</td>}
                <td>
                  <Icon name="chevron" size={16} />
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <Pagination pager={pager} libelle="incidents" />
    </div>
  );
}

export function Timeline({ entrees }: { entrees: EntreeHistorique[] }) {
  const liste = [...entrees].sort((a, b) => a.date.localeCompare(b.date));
  return (
    <ol className="timeline">
      {liste.map((item, i) => (
        <li className="timeline-item" key={`${item.date}-${i}`}>
          <div className={`timeline-icon ${item.automatique ? "automatic" : ""}`}>
            <Icon name={item.automatique ? "server" : "user"} size={15} />
          </div>
          <div>
            <Text className="timeline-time">{dateCourte(item.date)}</Text>
            <Text className="timeline-title">{item.libelle}</Text>
            <Text className="muted">
              {item.auteur}
              {item.interne ? " · visible par le CERT uniquement" : ""}
            </Text>
          </div>
          {i < liste.length - 1 && <i />}
        </li>
      ))}
    </ol>
  );
}

