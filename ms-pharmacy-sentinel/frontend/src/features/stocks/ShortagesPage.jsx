import React, { useState } from 'react';
import Button from '../../shared/ui/Button';
import Icon from '../../shared/ui/Icon';
import FormDrawer from '../../shared/ui/FormDrawer';
import { request } from '../../shared/api/request';
import useData from '../../shared/hooks/useData';
import { dateLabel, stockPath } from './stockDisplay';

export default function ShortagesPage({ office, token }) {
  const [revision, setRevision] = useState(0);
  const [open, setOpen] = useState(false);
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState('');
  const reports = useData('/shortages?status=REPORTED&limit=100&revision=' + revision, token, office.code);
  const catalogue = useData(open ? stockPath(office) : null, token);
  const items = catalogue.data?.filter(item => item.active) || [];
  const headers = { 'X-Pharmacy-Code': office.code };

  async function report(event) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    const item = items.find(candidate => candidate.medicationId === fields.get('medication'));
    if (!item || pending) return;
    setPending(true);
    setFailure('');
    try {
      await request('/shortages', { token, headers, method: 'POST', data: {
        medicationSystem: item.system, medicationCode: item.code, availability: fields.get('availability'),
      } });
      setOpen(false);
      setRevision(value => value + 1);
    } catch (error) {
      setFailure(error.message);
    } finally {
      setPending(false);
    }
  }

  return <>
    <div className="stock-section-heading"><h2>Signalements en cours</h2>
      <Button variant="primary" onClick={() => { setFailure(''); setOpen(true); }}>Signaler une rupture</Button>
    </div>
    <section className="registry-card stock-shortages">
      {reports.loading && <p className="feedback" role="status">Chargement des signalements…</p>}
      {reports.error && <p className="feedback error" role="alert">{reports.error}</p>}
      {reports.data?.length === 0 && <div className="stock-empty">
        <span><Icon name="search" /></span><h3>Aucun signalement en attente</h3>
        <p>Les ruptures déclarées pour cette officine apparaîtront ici.</p>
      </div>}
      {reports.data?.length > 0 && <div className="registry-table-scroll">
        <table className="registry-table registry-table-compact stock-table">
          <thead><tr><th scope="col">Système / Code</th><th scope="col">Disponibilité déclarée</th><th scope="col">Date du signalement</th></tr></thead>
          <tbody>{reports.data.map(row => <tr key={row.id}><td><code>{row.medicationSystem} · {row.medicationCode}</code></td>
            <td>{row.availability === 'LOW_STOCK' ? 'Stock faible' : 'Rupture de stock'}</td><td>{dateLabel(row.reportedAt)}</td></tr>)}</tbody>
        </table>
      </div>}
    </section>
    {open && <FormDrawer title="Signaler une rupture" description={office.name} onClose={() => setOpen(false)}>
      <form className="drawer-form" onSubmit={report}>
        <div className="drawer-body">
          {catalogue.loading && <p role="status">Chargement du catalogue…</p>}
          {catalogue.error && <p className="error" role="alert">{catalogue.error}</p>}
          {catalogue.data && !items.length && <p>Aucun médicament actif dans le catalogue.</p>}
          <fieldset className="drawer-section" disabled={pending || !items.length}>
            <label>Médicament *<select name="medication" defaultValue="" required>
              <option value="">Sélectionner un médicament</option>
              {items.map(item => <option key={item.medicationId} value={item.medicationId}>{item.name} · {item.code}</option>)}
            </select></label>
            <label>Disponibilité *<select name="availability"><option value="OUT_OF_STOCK">Rupture de stock</option>
              <option value="LOW_STOCK">Stock faible</option></select></label>
          </fieldset>
          {failure && <p className="error" role="alert">{failure}</p>}
        </div>
        <div className="drawer-footer"><Button onClick={() => setOpen(false)}>Annuler</Button>
          <Button type="submit" variant="primary" disabled={pending || !items.length}>{pending ? 'Envoi…' : 'Déclarer'}</Button>
        </div>
      </form>
    </FormDrawer>}
  </>;
}
