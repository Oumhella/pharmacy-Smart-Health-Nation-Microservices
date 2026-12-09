/** Connexion (déléguée à G1), choix de l'établissement actif (écran G1) et refus d'accès. */
import { useState } from "react";
import { COMPTES, type Compte } from "../data";
import { ESPACE_LIBELLE, espacesDuCompte, nomEtablissement } from "../domain";
import { Logo } from "../layout";
import { useStore } from "../store";
import type { ErreurAffichee } from "../api";
import { Badge, Button, Card, Icon, Modal, Text } from "../ui";

/**
 * Choix de l'établissement actif d'un RSSI rattaché à plusieurs établissements. G1 n'a pas d'écran pour
 * cela : il attend le paramètre etablissement_id sur /oauth2/authorize et le recopie dans la claim
 * etablissement_actif. En mode réel, « Continuer » redemande donc un jeton à G1 avec ce paramètre.
 */
function ChoixEtablissement({ ids, initial, onContinuer }: { ids: string[]; initial?: string; onContinuer: (id: string) => void }) {
  const [etab, setEtab] = useState(initial && ids.includes(initial) ? initial : ids[0]);
  return (
    <div className="standalone">
      <div className="standalone-top">
        <Badge tone="g1" icon="lock">
          Choix transmis à G1 · Smart Health ID
        </Badge>
      </div>
      <div className="select-place">
        <Text className="eyebrow">SMART HEALTH ID</Text>
        <h1 className="page-title">Choisissez votre établissement actif</h1>
        <Text className="page-subtitle">
          Votre compte est rattaché à plusieurs établissements. G1 place votre choix dans la claim
          « etablissement_actif » du jeton ; S3 ne vous montrera que les incidents de cet établissement.
        </Text>
        <div className="place-list" role="radiogroup" aria-label="Établissement actif">
          {ids.map((id) => (
            <button
              type="button"
              role="radio"
              aria-checked={etab === id}
              key={id}
              className={`place-card ${etab === id ? "selected" : ""}`}
              onClick={() => setEtab(id)}
            >
              <div className="place-icon">
                <Icon name="building" />
              </div>
              <div>
                <Text className="place-name">{nomEtablissement(id)}</Text>
                <Text className="muted">Code G1 : {id}</Text>
              </div>
              {etab === id && (
                <span className="radio-checked">
                  <Icon name="check" size={14} />
                </span>
              )}
            </button>
          ))}
        </div>
        <Button full onClick={() => onContinuer(etab)}>
          Continuer vers maCERT-Santé
        </Button>
      </div>
    </div>
  );
}

export function Connexion() {
  const s = useStore();
  const [etape, setEtape] = useState<"accueil" | "g1" | "chargement" | "etablissement">("accueil");
  const [choisi, setChoisi] = useState<Compte | null>(null);
  const [etab, setEtab] = useState("");

  const continuer = (c: Compte) => {
    setChoisi(c);
    if (c.etablissements.length > 1) {
      setEtab(c.etablissement_actif ?? c.etablissements[0]);
      setEtape("etablissement");
      return;
    }
    setEtape("chargement");
    window.setTimeout(() => s.connecter(c), 700);
  };

  // Mode réel : retour de G1 (échange du code PKCE, lecture de GET /moi) en cours
  if (etape === "chargement" || (s.modeReel && s.chargement))
    return (
      <div className="auth-loading">
        <div className="loader" />
        <Text className="login-title">Retour de Smart Health ID…</Text>
        <Text className="muted">Vérification de votre identité et de vos droits d’accès.</Text>
      </div>
    );

  // Mode réel : jeton G1 sans établissement actif (RSSI rattaché à plusieurs établissements)
  if (s.modeReel && s.etablissementsAChoisir)
    return <ChoixEtablissement ids={s.etablissementsAChoisir} onContinuer={s.choisirEtablissement} />;

  if (etape === "etablissement" && choisi)
    return <ChoixEtablissement ids={choisi.etablissements} initial={etab} onContinuer={(id) => s.connecter(choisi, id)} />;

  if (etape === "g1")
    return (
      <div className="standalone">
        <div className="standalone-top">
          <Badge tone="g1" icon="lock">
            Écran fourni par G1 · Smart Health ID (CIN + code OTP)
          </Badge>
        </div>
        <div className="select-place">
          <Text className="eyebrow">MODE DÉMONSTRATION</Text>
          <h1 className="page-title">Choisissez un compte de test</h1>
          <Text className="page-subtitle">
            En production, l’utilisateur saisit sa CIN puis le code OTP reçu. G1 renvoie un jeton
            contenant ses rôles ; S3 en déduit les espaces auxquels il a accès.
          </Text>
          <div className="account-list">
            {COMPTES.map((c) => {
              const ref = s.referents.find((r) => r.uid === c.uid);
              const espaces = espacesDuCompte(c.roles, Boolean(ref));
              return (
                <button type="button" key={c.uid} className="place-card" onClick={() => continuer(c)}>
                  <div className="avatar">
                    {c.nom
                      .split(" ")
                      .map((n) => n[0])
                      .join("")}
                  </div>
                  <div>
                    <Text className="place-name">{c.nom}</Text>
                    <Text className="muted">
                      uid {c.uid} · roles [{c.roles.join(", ")}]
                      {ref ? ` · référent ${ref.service}` : ""}
                    </Text>
                    <div className="chip-row">
                      {espaces.map((e) => (
                        <Badge key={e} tone="neutral">
                          {ESPACE_LIBELLE[e]}
                        </Badge>
                      ))}
                      {!espaces.length && <Badge tone="danger">Aucun accès à S3</Badge>}
                    </div>
                  </div>
                  <Icon name="chevron" />
                </button>
              );
            })}
          </div>
          <Button variant="ghost" onClick={() => setEtape("accueil")}>
            Retour
          </Button>
        </div>
      </div>
    );

  return (
    <div className="access-page">
      <div className="access-brand">
        <Logo />
        <div className="access-illustration">
          <div className="radar" />
          <Icon name="shield" size={72} />
        </div>
        <Text className="access-kicker">MAROC SMART HEALTH NATION · G4 · S3</Text>
        <Text className="access-hero">La cybersécurité au service de la santé.</Text>
        <Text className="access-copy">
          Un centre national pour détecter, qualifier et coordonner la réponse aux incidents de
          sécurité du secteur de la santé. Le CERT recommande ; les services et les hôpitaux appliquent.
        </Text>
      </div>
      <Card className="login-card">
        <Badge tone="safe" icon="shield">
          Service national sécurisé
        </Badge>
        <h1 className="login-title">Bienvenue</h1>
        {s.sessionExpiree && (
          <div className="notice notice-amber compact" role="alert">
            <Icon name="clock" />
            <Text>
              Votre session a expiré. Reconnectez-vous : aucune action n’a été enregistrée
              sans jeton valide.
            </Text>
          </div>
        )}
        {s.erreurConnexion && (
          <div className="notice notice-amber compact" role="alert">
            <Icon name="alert" />
            <Text>{s.erreurConnexion}</Text>
          </div>
        )}
        <Text className="login-copy">
          Connectez-vous avec votre identité professionnelle nationale pour accéder à votre espace.
        </Text>
        <Button full icon="lock" onClick={() => (s.modeReel ? s.seConnecterG1() : setEtape("g1"))}>
          Se connecter avec Smart Health ID
        </Button>
        <div className="divider">
          <span />
          Connexion déléguée à G1
          <span />
        </div>
        <div className="login-help">
          <Icon name="lock" />
          <Text>
            maCERT-Santé ne reçoit jamais votre mot de passe ni votre code OTP. L’authentification est
            gérée par Smart Health ID (ms-identite-ins).
          </Text>
        </div>
      </Card>
    </div>
  );
}

export function Refuse() {
  const s = useStore();
  return (
    <div className="standalone centered">
      <div className="error-code">403</div>
      <div className="denied-icon">
        <Icon name="lock" size={34} />
      </div>
      <h1 className="page-title">Accès refusé</h1>
      <Text className="page-subtitle narrow">
        {s.compte && s.espaces.length
          ? `Votre espace « ${ESPACE_LIBELLE[s.espace]} » ne permet pas d’accéder à cette page. Cette tentative a été tracée.`
          : "Votre compte n’a aucun rôle donnant accès à maCERT-Santé (ANALYSTE_CERT, DECLARANT_HOPITAL, SUPER_ADMIN ou référent enregistré)."}
      </Text>
      <Button variant="secondary" onClick={() => (s.compte && s.espaces.length ? s.changerEspace(s.espace) : s.connecter(null))}>
        {s.compte && s.espaces.length ? "Retour à mon espace" : "Retour à la connexion"}
      </Button>
    </div>
  );
}

/** Corps d'erreur affiché tel que renvoyé par S3 (§8.4), avec l'identifiant de corrélation. */
function CorpsErreur({ e }: { e: ErreurAffichee }) {
  const { correlation_id } = e;
  return (
    <>
      <Text className="muted small">
        Référence à communiquer au support : <code>{correlation_id}</code>
      </Text>
    </>
  );
}

const ICONE_ERREUR = (status: number) => (status === 404 ? "search" : status === 409 || status === 422 ? "alert" : status === 429 ? "clock" : "server");

/** Page en erreur (GET) : remplace le contenu de la page ; la navigation reste disponible. */
export function EtatErreur() {
  const s = useStore();
  const e = s.erreurPage!;
  return (
    <div className="etat-erreur" role="alert">
      <div className="error-code">{e.status}</div>
      <div className={`denied-icon ${e.status >= 500 ? "tone-red" : "tone-amber"}`}>
        <Icon name={ICONE_ERREUR(e.status)} size={34} />
      </div>
      <h1 className="page-title">{e.titre}</h1>
      <Text className="page-subtitle narrow">{e.conseil}</Text>
      <div className="button-row center">
        {e.rejouable && (
          <Button icon="refresh" onClick={s.recharger}>
            Réessayer
          </Button>
        )}
        <Button variant="secondary" onClick={() => s.changerEspace(s.espace)}>
          Retour à l’accueil de mon espace
        </Button>
      </div>
      <div className="etat-erreur-corps">
        <CorpsErreur e={e} />
      </div>
    </div>
  );
}

/** Erreur d'une action (POST, PATCH, DELETE) : affichée par-dessus le formulaire, qui reste rempli. */
export function ErreurAction() {
  const s = useStore();
  const e = s.erreurApi;
  if (!e) return null;
  const fermer = () => s.setErreurApi(null);
  const relire = e.status === 409 || e.status === 422;
  return (
    <Modal titre={`${e.status} · ${e.titre}`} onClose={fermer}>
      <div className={`notice ${e.status >= 500 ? "notice-red" : "notice-amber"}`}>
        <Icon name={ICONE_ERREUR(e.status)} />
        <Text>{e.conseil}</Text>
      </div>
      <CorpsErreur e={e} />
      <div className="modal-actions">
        {relire ? (
          <Button
            icon="refresh"
            onClick={() => {
              fermer();
              void s.actualiser(); // mode réel : GET de la version à jour
              s.toast("Incident relu : version à jour chargée (GET).");
            }}
          >
            Relire l’incident
          </Button>
        ) : (
          <Button onClick={fermer}>{e.rejouable ? "Compris, je réessaierai" : "Fermer"}</Button>
        )}
      </div>
    </Modal>
  );
}
