import { StatusBadge } from '../../../shared/layout/StatusBadge';

interface CertificationPlaceholderProps {
  title: string;
  phase: string;
  endpoints: string[];
}

export function CertificationPlaceholderPage({ title, phase, endpoints }: CertificationPlaceholderProps) {
  return (
    <section className="card">
      <div className="page-header">
        <div>
          <h1>{title}</h1>
          <p className="page-subtitle">Module S2 (`features/certification`) — prévu à l&apos;{phase}.</p>
        </div>
        <StatusBadge status="PLANNED" />
      </div>
      <p style={{ marginBottom: '0.6rem', fontSize: '0.9rem' }}>Endpoints backend S2 connectés :</p>
      <ul style={{ paddingLeft: '1.25rem', fontSize: '0.88rem', color: 'var(--text-muted)' }}>
        {endpoints.map((ep) => (
          <li key={ep} style={{ marginBottom: '0.25rem' }}>
            <code>{ep}</code>
          </li>
        ))}
      </ul>
    </section>
  );
}
