/**
 * Composants d'interface partagés (design system maCERT-Santé & SOC).
 * Règle d'accessibilité : la gravité est toujours portée par icône + texte + couleur.
 */
import { useEffect, useRef, useState, type ReactNode } from "react";
import { GRAVITE_LIBELLE, GRAVITE_TON, MINUTE, dureeLisible, type Gravite } from "./domain";

export type IconName =
  | "refresh"
  | "users"
  | "code"
  | "download"
  | "send"
  | "edit"
  | "trash"
  | "shield"
  | "grid"
  | "alert"
  | "plus"
  | "list"
  | "book"
  | "settings"
  | "bell"
  | "user"
  | "server"
  | "clock"
  | "search"
  | "chevron"
  | "check"
  | "building"
  | "brain"
  | "lock"
  | "mail"
  | "chart"
  | "link"
  | "logout"
  | "file"
  | "x";

const paths: Record<IconName, ReactNode> = {
  refresh: (
    <>
      <path d="M20 11a8 8 0 0 0-14.6-4.5L4 8" />
      <path d="M4 3v5h5M4 13a8 8 0 0 0 14.6 4.5L20 16" />
      <path d="M20 21v-5h-5" />
    </>
  ),
  users: (
    <>
      <circle cx="9" cy="8" r="3.5" />
      <path d="M2.5 20c.6-3.6 3.2-5.5 6.5-5.5s5.9 1.9 6.5 5.5" />
      <path d="M16 4.6a3.5 3.5 0 0 1 0 6.8M18 14.8c2 .6 3.2 2.4 3.5 5.2" />
    </>
  ),
  code: (
    <>
      <path d="m8 7-5 5 5 5M16 7l5 5-5 5M14 4l-4 16" />
    </>
  ),
  download: (
    <>
      <path d="M12 3v12M7 10l5 5 5-5M4 20h16" />
    </>
  ),
  send: (
    <>
      <path d="M21 3 10 14M21 3l-7 18-4-7-7-4 18-7Z" />
    </>
  ),
  edit: (
    <>
      <path d="M4 20h4L19 9l-4-4L4 16v4ZM13.5 6.5l4 4" />
    </>
  ),
  trash: (
    <>
      <path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13" />
    </>
  ),
  shield: (
    <>
      <path d="M12 3 4.8 6v5.2c0 4.4 3 8.3 7.2 9.8 4.2-1.5 7.2-5.4 7.2-9.8V6L12 3Z" />
      <path d="m9 12 2 2 4-5" />
    </>
  ),
  grid: (
    <>
      <rect x="3" y="3" width="7" height="7" rx="1" />
      <rect x="14" y="3" width="7" height="7" rx="1" />
      <rect x="3" y="14" width="7" height="7" rx="1" />
      <rect x="14" y="14" width="7" height="7" rx="1" />
    </>
  ),
  alert: (
    <>
      <path d="m12 3 10 18H2L12 3Z" />
      <path d="M12 9v5" />
      <path d="M12 17.5h.01" />
    </>
  ),
  plus: (
    <>
      <path d="M12 5v14M5 12h14" />
    </>
  ),
  list: (
    <>
      <path d="M9 6h12M9 12h12M9 18h12" />
      <circle cx="4" cy="6" r="1" />
      <circle cx="4" cy="12" r="1" />
      <circle cx="4" cy="18" r="1" />
    </>
  ),
  book: (
    <>
      <path d="M4 4h6a3 3 0 0 1 3 3v14a3 3 0 0 0-3-3H4V4ZM20 4h-4a3 3 0 0 0-3 3v14a3 3 0 0 1 3-3h4V4Z" />
    </>
  ),
  settings: (
    <>
      <circle cx="12" cy="12" r="3" />
      <path d="M19.4 15a1.7 1.7 0 0 0 .3 1.9l.1.1-2.8 2.8-.1-.1a1.7 1.7 0 0 0-1.9-.3 1.7 1.7 0 0 0-1 1.6v.2h-4V21a1.7 1.7 0 0 0-1-1.6 1.7 1.7 0 0 0-1.9.3l-.1.1L4.2 17l.1-.1a1.7 1.7 0 0 0 .3-1.9A1.7 1.7 0 0 0 3 14H2.8v-4H3a1.7 1.7 0 0 0 1.6-1 1.7 1.7 0 0 0-.3-1.9L4.2 7 7 4.2l.1.1a1.7 1.7 0 0 0 1.9.3A1.7 1.7 0 0 0 10 3V2.8h4V3a1.7 1.7 0 0 0 1 1.6 1.7 1.7 0 0 0 1.9-.3l.1-.1L19.8 7l-.1.1a1.7 1.7 0 0 0-.3 1.9 1.7 1.7 0 0 0 1.6 1h.2v4H21a1.7 1.7 0 0 0-1.6 1Z" />
    </>
  ),
  bell: (
    <>
      <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" />
    </>
  ),
  user: (
    <>
      <circle cx="12" cy="8" r="4" />
      <path d="M4 21a8 8 0 0 1 16 0" />
    </>
  ),
  server: (
    <>
      <rect x="3" y="4" width="18" height="6" rx="2" />
      <rect x="3" y="14" width="18" height="6" rx="2" />
      <path d="M7 7h.01M7 17h.01" />
    </>
  ),
  clock: (
    <>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </>
  ),
  search: (
    <>
      <circle cx="10.5" cy="10.5" r="6.5" />
      <path d="m16 16 5 5" />
    </>
  ),
  chevron: (
    <>
      <path d="m9 18 6-6-6-6" />
    </>
  ),
  check: (
    <>
      <path d="m5 12 4 4L19 6" />
    </>
  ),
  building: (
    <>
      <path d="M4 21V5l8-3 8 3v16M8 8h2M14 8h2M8 12h2M14 12h2M9 21v-5h6v5" />
    </>
  ),
  brain: (
    <>
      <path d="M9.5 4A3.5 3.5 0 0 0 6 7.5v.4A4 4 0 0 0 5 15a4 4 0 0 0 4 4h1V5.5A1.5 1.5 0 0 0 8.5 4M14.5 4A3.5 3.5 0 0 1 18 7.5v.4a4 4 0 0 1 1 7.1 4 4 0 0 1-4 4h-1V5.5A1.5 1.5 0 0 1 15.5 4" />
      <path d="M6 10h4M14 9h4M7 15h3M14 14h3" />
    </>
  ),
  lock: (
    <>
      <rect x="4" y="10" width="16" height="11" rx="2" />
      <path d="M8 10V7a4 4 0 0 1 8 0v3M12 14v3" />
    </>
  ),
  mail: (
    <>
      <rect x="3" y="5" width="18" height="14" rx="2" />
      <path d="m3 7 9 6 9-6" />
    </>
  ),
  chart: (
    <>
      <path d="M4 20V10M10 20V4M16 20v-7M22 20H2" />
    </>
  ),
  link: (
    <>
      <path d="M10 13a5 5 0 0 0 7.5.5l2-2a5 5 0 0 0-7-7l-1 1M14 11a5 5 0 0 0-7.5-.5l-2 2a5 5 0 0 0 7 7l1-1" />
    </>
  ),
  logout: (
    <>
      <path d="M10 17l5-5-5-5M15 12H3M14 4h5a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-5" />
    </>
  ),
  file: (
    <>
      <path d="M6 2h8l4 4v16H6V2Z" />
      <path d="M14 2v5h5M9 12h6M9 16h6" />
    </>
  ),
  x: (
    <>
      <path d="m6 6 12 12M18 6 6 18" />
    </>
  ),
};

export function Icon({ name, size = 18 }: { name: IconName; size?: number }) {
  return (
    <svg
      className="icon"
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden
    >
      {paths[name]}
    </svg>
  );
}

export function Text({ className = "", children }: { className?: string; children: ReactNode }) {
  return <div className={className}>{children}</div>;
}

export function Button({
  children,
  icon,
  variant = "primary",
  onClick,
  disabled = false,
  full = false,
  title,
}: {
  children: ReactNode;
  icon?: IconName;
  variant?: "primary" | "secondary" | "danger" | "ghost";
  onClick?: () => void;
  disabled?: boolean;
  full?: boolean;
  title?: string;
}) {
  return (
    <button
      type="button"
      className={`btn btn-${variant} ${full ? "btn-full" : ""}`}
      onClick={onClick}
      disabled={disabled}
      title={title}
    >
      {icon && <Icon name={icon} />}
      <span>{children}</span>
    </button>
  );
}

export function Badge({ children, tone = "neutral", icon }: { children: ReactNode; tone?: string; icon?: IconName }) {
  return (
    <span className={`badge badge-${tone}`}>
      {icon && <Icon name={icon} size={14} />} {children}
    </span>
  );
}

export function SeverityBadge({ level }: { level: Gravite }) {
  return (
    <Badge tone={GRAVITE_TON[level]} icon="alert">
      {GRAVITE_LIBELLE[level]}
    </Badge>
  );
}

export function Status({ children, tone = "blue" }: { children: ReactNode; tone?: string }) {
  return (
    <span className={`status status-${tone}`}>
      <i />
      {children}
    </span>
  );
}

/** Heure courante, rafraîchie chaque seconde (comptes à rebours). */
export function useMaintenant(periodeMs = 1000) {
  const [maintenant, setMaintenant] = useState(Date.now());
  useEffect(() => {
    const t = window.setInterval(() => setMaintenant(Date.now()), periodeMs);
    return () => window.clearInterval(t);
  }, [periodeMs]);
  return maintenant;
}

/**
 * Compte à rebours vers une échéance ISO. Orange sous `alerteMin`, rouge si dépassée.
 * `fige` affiche un texte fixe (ex. « Qualifié en 46 min »).
 */
export function Deadline({
  echeance,
  prefixe = "",
  alerteMin = 60,
  fige,
}: {
  echeance?: string;
  prefixe?: string;
  alerteMin?: number;
  fige?: string;
}) {
  const maintenant = useMaintenant();
  if (fige || !echeance)
    return (
      <span className="deadline deadline-safe">
        <Icon name="check" size={15} />
        {fige}
      </span>
    );
  const reste = new Date(echeance).getTime() - maintenant;
  const ton = reste < 0 ? "danger" : reste < alerteMin * MINUTE ? "warn" : "safe";
  let texte: string;
  if (reste < 0) texte = `En retard de ${dureeLisible(reste)}`;
  else if (reste < 3600_000) {
    const s = Math.floor(reste / 1000);
    texte = `${Math.floor(s / 60)} min ${String(s % 60).padStart(2, "0")} s restantes`;
  } else texte = `${dureeLisible(reste)} restantes`;
  return (
    <span className={`deadline deadline-${ton}`} role="timer">
      <Icon name="clock" size={15} />
      {prefixe}
      {texte}
    </span>
  );
}

export function Field({
  label,
  placeholder,
  icon,
  value,
  multiline = false,
  onChange,
  error,
  type = "text",
  maxLength,
  hint,
  readOnly,
}: {
  label: string;
  placeholder?: string;
  icon?: IconName;
  value?: string;
  multiline?: boolean;
  onChange?: (value: string) => void;
  error?: string;
  type?: string;
  maxLength?: number;
  hint?: string;
  readOnly?: boolean;
}) {
  const props = {
    placeholder,
    maxLength,
    readOnly: readOnly ?? !onChange,
    value: value ?? "",
    onChange: (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => onChange?.(e.target.value),
    "aria-invalid": Boolean(error),
  };
  return (
    <label className={`field ${error ? "field-error" : ""}`}>
      <span>{label}</span>
      <div className={`control ${multiline ? "textarea" : ""}`}>
        {icon && <Icon name={icon} />}
        {multiline ? <textarea {...props} /> : <input type={type} {...props} />}
      </div>
      {hint && !error && (
        <small className="field-hint">
          {hint}
          {maxLength ? ` · ${(value ?? "").length}/${maxLength}` : ""}
        </small>
      )}
      {error && <small className="error-text">{error}</small>}
    </label>
  );
}

export type Option = { value: string; label: string };

export function Select({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: Option[];
  onChange: (value: string) => void;
}) {
  return (
    <label className="field">
      <span>{label}</span>
      <div className="control">
        <select value={value} onChange={(e) => onChange(e.target.value)}>
          {options.map((o) => (
            <option value={o.value} key={o.value}>
              {o.label}
            </option>
          ))}
        </select>
        <Icon name="chevron" size={16} />
      </div>
    </label>
  );
}

export function Card({ children, className = "" }: { children: ReactNode; className?: string }) {
  return <section className={`card ${className}`}>{children}</section>;
}

/** Fenêtre modale : focus piégé sur le premier champ, fermeture par Échap ou clic extérieur. */
export function Modal({
  titre,
  surtitre = "ACTION TRACÉE",
  onClose,
  children,
}: {
  titre: string;
  surtitre?: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const precedent = document.activeElement as HTMLElement | null;
    ref.current?.querySelector<HTMLElement>("textarea, input, select, button.btn")?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
      if (e.key === "Tab" && ref.current) {
        const f = ref.current.querySelectorAll<HTMLElement>("button, input, select, textarea");
        if (!f.length) return;
        const first = f[0];
        const last = f[f.length - 1];
        if (e.shiftKey && document.activeElement === first) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && document.activeElement === last) {
          e.preventDefault();
          first.focus();
        }
      }
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      precedent?.focus();
    };
  }, [onClose]);
  return (
    <div className="modal-backdrop" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="card modal" role="dialog" aria-modal="true" aria-label={titre} ref={ref}>
        <div className="modal-head">
          <div>
            <Text className="label">{surtitre}</Text>
            <Text className="modal-title">{titre}</Text>
          </div>
          <button type="button" aria-label="Fermer" onClick={onClose}>
            <Icon name="x" />
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}

/** Ligne de tableau cliquable aussi au clavier (Entrée / Espace). */
export function rowProps(onOpen?: () => void) {
  if (!onOpen) return {};
  return {
    tabIndex: 0,
    role: "button" as const,
    onClick: onOpen,
    onKeyDown: (e: React.KeyboardEvent) => {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        onOpen();
      }
    },
  };
}

/* ------------------------------------------------------------------ */
/* Pagination (§8.3 : { content, page, size, total })                  */
/* ------------------------------------------------------------------ */

export type Pager<T> = { items: T[]; page: number; pages: number; total: number; taille: number; aller: (p: number) => void };

/** Découpe une liste en pages ; dans le vrai front, `page` et `size` partent dans la requête GET. */
export function usePagination<T>(liste: T[], taille = 10): Pager<T> {
  const [page, setPage] = useState(0);
  // Nouveau filtre ou nouvel onglet : retour à la première page.
  useEffect(() => setPage(0), [liste.length]);
  const pages = Math.max(1, Math.ceil(liste.length / taille));
  const p = Math.min(page, pages - 1);
  return { items: liste.slice(p * taille, (p + 1) * taille), page: p, pages, total: liste.length, taille, aller: setPage };
}

export function Pagination<T>({ pager, libelle = "éléments" }: { pager: Pager<T>; libelle?: string }) {
  if (pager.total <= pager.taille) return null;
  const debut = pager.page * pager.taille + 1;
  const fin = Math.min(pager.total, debut + pager.taille - 1);
  return (
    <nav className="pagination" aria-label="Pagination">
      <span className="muted">
        {debut}–{fin} sur {pager.total} {libelle}
      </span>
      <div className="pagination-pages">
        <button type="button" disabled={pager.page === 0} onClick={() => pager.aller(pager.page - 1)} aria-label="Page précédente">
          ‹
        </button>
        {Array.from({ length: pager.pages }, (_, k) => (
          <button type="button" key={k} className={k === pager.page ? "active" : ""} aria-current={k === pager.page ? "page" : undefined} onClick={() => pager.aller(k)}>
            {k + 1}
          </button>
        ))}
        <button type="button" disabled={pager.page >= pager.pages - 1} onClick={() => pager.aller(pager.page + 1)} aria-label="Page suivante">
          ›
        </button>
      </div>
      <code className="pagination-api">?page={pager.page}&amp;size={pager.taille}</code>
    </nav>
  );
}

/** Squelette affiché pendant un GET lent (S3 répond normalement en moins de 1 s, §8.7). */
export function Squelette() {
  return (
    <div className="squelette" aria-busy="true" aria-live="polite">
      <span className="sr-only">Chargement…</span>
      <i className="sq-titre" />
      <i className="sq-sous-titre" />
      <div className="sq-cartes">
        <i />
        <i />
        <i />
        <i />
      </div>
      <i className="sq-bloc" />
    </div>
  );
}
