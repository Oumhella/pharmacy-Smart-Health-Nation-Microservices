import React, { useEffect, useState } from 'react';
import OfficinesLayout from '../components/OfficinesLayout';
import Button from '../../../shared/ui/Button';
import StatusBadge from '../../../shared/ui/StatusBadge';
import Pagination from '../../../shared/ui/Pagination';
import { request } from '../../../shared/api/request';
import { privatePharmacyApplications } from '../paths';
import './private-applications.css';

const api = '/admin/pharmacy-integration-requests';
const statusLabels = {
  RECEIVED: 'À examiner', UNDER_REVIEW: 'En examen', APPROVED: 'Approuvée', REJECTED: 'Refusée',
};
const dateFormat = new Intl.DateTimeFormat('fr-MA', { dateStyle: 'medium', timeStyle: 'short' });

function formatDate(value) {
  return value ? dateFormat.format(new Date(value)) : '—';
}

function personName(person) {
  return [person?.prenom, person?.nom].filter(Boolean).join(' ') || 'Non renseigné';
}

function Field({ label, children }) {
  return <div className="private-application-field"><dt>{label}</dt><dd>{children || '—'}</dd></div>;
}

export default function PrivatePharmacyApplicationsPage({ token }) {
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(25);
  const [refresh, setRefresh] = useState(0);
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [selectedId, setSelectedId] = useState('');
  const [detail, setDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState('');
  const [note, setNote] = useState('');
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState('');
  const [message, setMessage] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      setLoading(true);
      setError('');
      const query = new URLSearchParams({ page: String(page), size: String(size) });
      if (status) query.set('status', status);
      try {
        const data = await request(`${api}?${query}`, { token, signal: controller.signal });
        if (!controller.signal.aborted) setResult(data);
      } catch (failure) {
        if (!controller.signal.aborted) setError(failure.message);
      } finally {
        if (!controller.signal.aborted) setLoading(false);
      }
    }
    load();
    return () => controller.abort();
  }, [token, page, size, status, refresh]);

  useEffect(() => {
    if (!selectedId) {
      setDetail(null);
      return undefined;
    }
    const controller = new AbortController();
    async function loadDetail() {
      setDetailLoading(true);
      setDetailError('');
      try {
        const data = await request(`${api}/${encodeURIComponent(selectedId)}`, { token, signal: controller.signal });
        if (!controller.signal.aborted) setDetail(data);
      } catch (failure) {
        if (!controller.signal.aborted) setDetailError(failure.message);
      } finally {
        if (!controller.signal.aborted) setDetailLoading(false);
      }
    }
    loadDetail();
    return () => controller.abort();
  }, [token, selectedId, refresh]);

  async function performAction(action) {
    if (!detail) return;
    if (action === 'reject' && !note.trim()) {
      setActionError('Indiquez le motif du refus.');
      return;
    }
    if (action === 'approve' && !window.confirm(
      'Confirmer la création du compte pharmacien G1 et de l’officine privée ?')) return;
    setPending(true);
    setActionError('');
    setMessage('');
    try {
      const body = action === 'review' ? undefined : { note: note.trim() || null };
      const updated = await request(`${api}/${encodeURIComponent(detail.requestId)}/${action}`, {
        token, method: 'POST', data: body,
      });
      setDetail(updated);
      setRefresh(value => value + 1);
      setNote('');
      setMessage(action === 'approve'
        ? `Demande approuvée. Officine créée : ${updated.createdPharmacyCode}.`
        : action === 'reject' ? 'Demande refusée.' : 'La demande est maintenant en examen.');
    } catch (failure) {
      setActionError(failure.message);
    } finally {
      setPending(false);
    }
  }

  const items = result?.items || [];
  const pagination = {
    page: page + 1, size, total: result?.totalElements || 0,
    setPage: value => setPage(value - 1),
    setSize: value => { setSize(value); setPage(0); },
  };
  const form = detail?.formPayload || {};
  const applicant = form.applicant || {};
  const pharmacy = form.pharmacy || {};
  const pharmacist = form.responsiblePharmacist || {};

  return <OfficinesLayout compact title="Demandes d’intégration privée"
    subtitle="Examinez les demandes transmises par le service multilingue. La validation crée le compte G1 et rattache le pharmacien à l’officine."
    action={<Button href={privatePharmacyApplications}>Actualiser</Button>}>
    {message && <p className="private-application-message" role="status">{message}</p>}
    <section className="registry-section" aria-labelledby="private-application-list-title">
      <div className="registry-section-title">
        <h2 id="private-application-list-title">File des demandes</h2>
        <span>{result ? `${result.totalElements} demande(s)` : ''}</span>
      </div>
      <div className="registry-card">
        <div className="private-application-toolbar">
          <label htmlFor="private-application-status">Filtrer par statut</label>
          <select id="private-application-status" value={status} onChange={event => { setStatus(event.target.value); setPage(0); }}>
            <option value="">Tous les statuts</option>
            {Object.entries(statusLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </div>
        {loading ? <p className="private-application-feedback" role="status">Chargement des demandes…</p>
          : error ? <p className="private-application-feedback error" role="alert">{error}</p>
            : !items.length ? <p className="private-application-feedback">Aucune demande pour ce filtre.</p>
              : <div className="registry-table-scroll" role="region" aria-label="Demandes privées" tabIndex={0}>
                <table className="registry-table registry-table-compact private-applications-table">
                  <thead><tr><th scope="col">Pharmacie</th><th scope="col">Demandeur</th>
                    <th scope="col">Pharmacien responsable</th><th scope="col">Reçue le</th><th scope="col">Statut</th><th scope="col">Action</th></tr></thead>
                  <tbody>{items.map(item => <tr key={item.requestId}>
                    <td><strong>{item.pharmacyName || 'Nom non renseigné'}</strong>
                      <small>{[item.communeCode, item.provinceCode, item.regionCode].filter(Boolean).join(' · ')}</small></td>
                    <td>{item.applicantName || '—'}<small>{item.applicantEmail || ''}</small></td>
                    <td>{item.responsiblePharmacistName || '—'}</td>
                    <td>{formatDate(item.submittedAt)}</td>
                    <td><span className={`private-application-status status-${item.status?.toLowerCase()}`}>{statusLabels[item.status] || item.status}</span></td>
                    <td><Button onClick={() => { setSelectedId(item.requestId); setNote(''); setActionError(''); }}>
                      {selectedId === item.requestId ? 'Demande ouverte' : 'Examiner'}
                    </Button></td>
                  </tr>)}</tbody>
                </table>
              </div>}
        {!loading && !error && <Pagination {...pagination} />}
      </div>
    </section>

    {selectedId && <section className="registry-section private-application-detail" aria-labelledby="private-application-detail-title">
      <div className="registry-section-title"><h2 id="private-application-detail-title">Détail de la demande</h2>
        <Button onClick={() => { setSelectedId(''); setMessage(''); }}>Fermer</Button></div>
      <div className="registry-card private-application-detail-card">
        {detailLoading ? <p className="private-application-feedback" role="status">Chargement du dossier…</p>
          : detailError ? <p className="private-application-feedback error" role="alert">{detailError}</p>
            : detail && <>
              <div className="private-application-detail-heading">
                <div><h3>{pharmacy.name || 'Pharmacie sans nom'}</h3>
                  <p>Reçue le {formatDate(detail.submittedAt)} · Langue du formulaire : {form.formLanguage || '—'}</p></div>
                <span className={`private-application-status status-${detail.status?.toLowerCase()}`}>{statusLabels[detail.status] || detail.status}</span>
              </div>
              <dl className="private-application-fields">
                <Field label="Adresse de l’officine">{pharmacy.address}</Field>
                <Field label="Territoire">{[pharmacy.communeCode, pharmacy.provinceCode, pharmacy.regionCode].filter(Boolean).join(' · ')}</Field>
                <Field label="Téléphone de l’officine">{pharmacy.phone}</Field>
                <Field label="N° d’autorisation">{pharmacy.authorizationNumber}</Field>
                <Field label="Demandeur">{personName(applicant)}</Field>
                <Field label="Qualité du demandeur">{applicant.qualite}</Field>
                <Field label="E-mail du demandeur">{applicant.email && <a href={`mailto:${applicant.email}`}>{applicant.email}</a>}</Field>
                <Field label="Téléphone du demandeur">{applicant.telephone}</Field>
                <Field label="Pharmacien responsable">{personName(pharmacist)}</Field>
                <Field label="CIN">{pharmacist.cin}</Field>
                <Field label="E-mail du pharmacien">{pharmacist.email && <a href={`mailto:${pharmacist.email}`}>{pharmacist.email}</a>}</Field>
                <Field label="Téléphone du pharmacien">{pharmacist.telephone}</Field>
                <Field label="Identifiant de demande externe"><code>{detail.externalRequestId}</code></Field>
                <Field label="Consentement">{form.consent ? 'Confirmé' : 'Non confirmé'}</Field>
              </dl>
              <section className="private-application-documents" aria-labelledby="private-application-documents-title">
                <h3 id="private-application-documents-title">Pièces jointes</h3>
                {!form.documents?.length ? <p>Aucune pièce jointe.</p> : <ul>{form.documents.map((document, index) => <li key={`${document.filename}-${index}`}>
                  {document.contentBase64
                    ? <a download={document.filename} href={`data:${document.contentType || 'application/octet-stream'};base64,${document.contentBase64}`}>{document.filename}</a>
                    : <span>{document.filename} <small>(fichier non transmis)</small></span>}
                  <small>{document.contentType || 'type inconnu'}</small>
                </li>)}</ul>}
              </section>
              {detail.reviewedAt && <p className="private-application-review-note">
                Traitée le {formatDate(detail.reviewedAt)}{detail.reviewedByUid ? ` par ${detail.reviewedByUid}` : ''}
                {detail.reviewNote && <> · Motif/commentaire : {detail.reviewNote}</>}
                {detail.createdPharmacyCode && <> · Officine créée : <code>{detail.createdPharmacyCode}</code></>}
              </p>}
              {(detail.status === 'RECEIVED' || detail.status === 'UNDER_REVIEW') && <div className="private-application-actions">
                {detail.status === 'RECEIVED' ? <>
                  <p>La demande citoyenne n’a encore créé ni officine ni compte G1.</p>
                  <Button variant="primary" disabled={pending} onClick={() => performAction('review')}>Commencer l’examen</Button>
                </> : <>
                  <label htmlFor="private-application-note">Commentaire de traitement {detail.status === 'UNDER_REVIEW' && '(motif obligatoire pour un refus)'}</label>
                  <textarea id="private-application-note" maxLength={1000} rows={3} value={note} onChange={event => setNote(event.target.value)} />
                  <div className="private-application-action-buttons">
                    <Button variant="primary" disabled={pending} onClick={() => performAction('approve')}>
                      {pending ? 'Traitement…' : 'Approuver et créer l’officine'}
                    </Button>
                    <Button variant="danger-link" disabled={pending || !note.trim()} onClick={() => performAction('reject')}>
                      Refuser la demande
                    </Button>
                  </div>
                </>}
                {actionError && <p className="error" role="alert">{actionError}</p>}
              </div>}
            </>}
      </div>
    </section>}
  </OfficinesLayout>;
}
