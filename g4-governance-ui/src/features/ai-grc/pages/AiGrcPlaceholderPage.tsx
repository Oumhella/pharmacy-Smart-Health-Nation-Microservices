import { Link } from 'react-router-dom';

interface AiGrcPlaceholderProps {
  title: string;
  description: string;
}

export function AiGrcPlaceholderPage({ title, description }: AiGrcPlaceholderProps) {
  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>{title}</h1>
          <p className="page-subtitle">{description}</p>
        </div>
      </div>

      <section className="card stack" style={{ gap: '0.75rem' }}>
        <span className="badge badge-neutral" style={{ alignSelf: 'flex-start' }}>
          Module en cours d&apos;intégration
        </span>
        <p style={{ fontSize: '0.88rem', color: 'var(--text-muted)', maxWidth: '68ch' }}>
          Cet espace sera alimenté par le registre de gouvernance des IA (AI-GRC). En attendant, un dossier de
          certification peut être ouvert directement à partir de l&apos;identifiant d&apos;un système d&apos;IA
          enregistré.
        </p>
        <div>
          <Link to="/certification/dossiers/mine?aiId=ai-7f3a21" className="btn btn-primary">
            Ouvrir un dossier de certification
          </Link>
        </div>
      </section>
    </div>
  );
}
