import React, { useState } from 'react';
import { request } from '../../../shared/api/request';
import useData from '../../../shared/hooks/useData';
import Button from '../../../shared/ui/Button';
import FormDrawer from '../../../shared/ui/FormDrawer';
import Icon from '../../../shared/ui/Icon';
import StatusBadge from '../../../shared/ui/StatusBadge';
import { stockPath } from '../../stocks/stockDisplay';

const base = '/shortages';

export default function PharmacistShortagesPage({ token, office }) {
  const [revision, setRevision] = useState(0);
  const [open, setOpen] = useState(false);
  const [selectedMedication, setSelectedMedication] = useState('');
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState('');
  const [notice, setNotice] = useState('');
  const officeCode = office.code;
  const reports = useData(`${base}?limit=100&revision=${revision}`, token, officeCode);
  const catalogue = useData(open ? stockPath(office) : null, token);
  const items = catalogue.data?.filter(item => item.active) || [];

  async function report(event) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    const item = items.find(candidate => candidate.medicationId === fields.get('medication'));
    if (!item || pending) return;

    setPending(true);
    setFailure('');
    setNotice('');
    try {
      await request(base, { token, method: 'POST', headers: { 'X-Pharmacy-Code': officeCode }, data: {
        medicationSystem: item.system,
        medicationCode: item.code,
        availability: fields.get('availability'),
      } });
      setOpen(false);
      setSelectedMedication('');
      setRevision(value => value + 1);
      setNotice('Signalement enregistré.');
    } catch (error) {
      setFailure(error.message);
    } finally {
      setPending(false);
    }
  }

  async function resolve(id) {
    setPending(true);
    setFailure('');
    setNotice('');
    try {
      await request(`${base}/${id}/resolve`, { token, method: 'POST', headers: { 'X-Pharmacy-Code': officeCode } });
      setRevision(value => value + 1);
      setNotice('Signalement marqué comme résolu.');
    } catch (error) {
      setFailure(error.message);
    } finally {
      setPending(false);
    }
  }

  return <>
    <section className="safety-panel">
      <div className="safety-panel-heading">
        <div><h2>Historique des signalements</h2><p>Les signalements actifs et résolus de cette officine sont regroupés ici.</p></div>
        <Button variant="primary" onClick={() => { setFailure(''); setOpen(true); }}><Icon name="plus" /> Signaler une rupture</Button>
      </div>
      {reports.loading && <p className="feedback" role="status">Chargement des signalements…</p>}
      {reports.error && <p className="safety-feedback error" role="alert">{reports.error}</p>}
      {reports.data && !reports.data.length && <p className="feedback">Aucun signalement enregistré pour cette officine.</p>}
      {reports.data?.length > 0 && <div className="registry-card registry-table-scroll">
        <table className="registry-table registry-table-compact safety-table">
          <thead><tr><th>Médicament</th><th>Disponibilité</th><th>État</th><th>Signalé le</th><th>Résolu le</th><th>Action</th></tr></thead>
          <tbody>{reports.data.map(report => <tr key={report.id}>
            <td><code>{report.medicationCode}</code><small>{report.medicationSystem}</small></td>
            <td>{report.availability === 'OUT_OF_STOCK' ? 'Rupture de stock' : 'Stock faible'}</td>
            <td><StatusBadge enabled={report.status === 'REPORTED'} positive="Actif" negative="Résolu" /></td>
            <td>{formatDate(report.reportedAt)}</td><td>{formatDate(report.resolvedAt)}</td>
            <td>{report.status === 'REPORTED' && <Button variant="text" disabled={pending} onClick={() => resolve(report.id)}>Marquer résolu</Button>}</td>
          </tr>)}</tbody>
        </table>
      </div>}
    </section>

    {notice && <p className="safety-feedback success" role="status">{notice}</p>}
    {failure && <p className="safety-feedback error" role="alert">{failure}</p>}

    {open && <FormDrawer title="Signaler une rupture" description={office.name} onClose={() => setOpen(false)}>
      <form className="drawer-form" onSubmit={report}>
        <div className="drawer-body">
          {catalogue.loading && <p role="status">Chargement du catalogue…</p>}
          {catalogue.error && <p className="error" role="alert">{catalogue.error}</p>}
          {catalogue.data && !items.length && <p>Aucun médicament actif dans le catalogue de cette officine.</p>}
          <fieldset className="drawer-section" disabled={pending || !items.length}>
            <label>Médicament *<select name="medication" value={selectedMedication} onChange={event => setSelectedMedication(event.target.value)} required>
              <option value="">Sélectionner un médicament</option>
              {items.map(item => <option key={item.medicationId} value={item.medicationId}>{item.name} · {item.code}</option>)}
            </select></label>
            <label>Disponibilité *<select name="availability" defaultValue="OUT_OF_STOCK">
              <option value="OUT_OF_STOCK">Rupture de stock</option>
              <option value="LOW_STOCK">Stock faible</option>
            </select></label>
          </fieldset>
          {failure && <p className="error" role="alert">{failure}</p>}
        </div>
        <div className="drawer-footer">
          <Button onClick={() => setOpen(false)}>Annuler</Button>
          <Button type="submit" variant="primary" disabled={pending || !selectedMedication || !items.length}>
            {pending ? 'Envoi…' : 'Déclarer'}
          </Button>
        </div>
      </form>
    </FormDrawer>}
  </>;
}

function formatDate(value) {
  return value ? new Date(value).toLocaleString('fr-MA') : '—';
}
