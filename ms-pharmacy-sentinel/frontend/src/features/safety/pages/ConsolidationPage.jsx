import React, { useState } from 'react';
import AdminLayout from '../../../shared/layout/PharmacyAdminLayout';
import { request } from '../../../shared/api/request';
import Button from '../../../shared/ui/Button';
import KpiStrip from '../../../shared/ui/KpiStrip';
import Icon from '../../../shared/ui/Icon';

const levels = ['REGION', 'PROVINCE', 'COMMUNE'];
const number = new Intl.NumberFormat('fr-MA');

export default function ConsolidationPage({ token }) {
  const [level, setLevel] = useState('REGION');
  const [medicationSystem, setMedicationSystem] = useState('');
  const [medicationCode, setMedicationCode] = useState('');
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  async function load(event) {
    event?.preventDefault();
    if (Boolean(medicationSystem.trim()) !== Boolean(medicationCode.trim())) {
      setError('Renseignez ensemble le système et le code médicament, ou laissez les deux vides.');
      return;
    }
    setLoading(true); setError('');
    const params = new URLSearchParams({ level });
    if (medicationSystem.trim()) params.set('medicationSystem', medicationSystem.trim());
    if (medicationCode.trim()) params.set('medicationCode', medicationCode.trim());
    try { setResult(await request(`/shortages/consolidations?${params}`, { token })); }
    catch (failure) { setError(failure.message); setResult(null); }
    finally { setLoading(false); }
  }

  const rows = result?.results || [];
  const reporting = rows.reduce((sum, row) => sum + row.reportingPharmacyCount, 0);

  return <AdminLayout compact title="Consolidation territoriale des ruptures"
    subtitle="Vue agrégée des signalements actifs, selon les territoires rattachés aux officines.">
    <div className="safety-disclaimer"><Icon name="pin" /> Résultat indicatif fondé sur les signalements reçus; il ne constitue pas une confirmation officielle de rupture.</div>
    <form className="safety-filter-card" onSubmit={load}>
      <label>Niveau territorial<select value={level} onChange={event => setLevel(event.target.value)}>
        {levels.map(value => <option key={value} value={value}>{value === 'REGION' ? 'Région' : value === 'PROVINCE' ? 'Province' : 'Commune'}</option>)}
      </select></label>
      <label>Système médicament (optionnel)<input value={medicationSystem} onChange={event => setMedicationSystem(event.target.value)} placeholder="urn:..." /></label>
      <label>Code médicament (optionnel)<input value={medicationCode} onChange={event => setMedicationCode(event.target.value)} placeholder="Code exact" /></label>
      <Button type="submit" variant="primary" disabled={loading}><Icon name="filter" />{loading ? 'Calcul…' : 'Actualiser'}</Button>
    </form>
    {error && <p className="safety-feedback error" role="alert">{error}</p>}
    {result && <>
      <KpiStrip items={[
        ['Lignes territoire / médicament', rows.length],
        ['Officines avec territoire manquant', result.unmappedPharmacyCount],
        ['Officines signalantes (somme des lignes)', reporting],
      ]} />
      <section className="safety-source-note">
        <strong>Source :</strong> {result.territorySource} <span>· Calculé le {new Date(result.asOf).toLocaleString('fr-MA')}</span>
      </section>
      <section className="registry-section">
        <div className="registry-section-title"><h2>Signalements actifs par territoire</h2><span>{number.format(rows.length)} lignes</span></div>
        <div className="registry-card">
          {rows.length ? <div className="registry-table-scroll"><table className="registry-table registry-table-compact safety-table">
            <thead><tr><th>Territoire</th><th>Code</th><th>Parent</th><th>Médicament</th><th>Officines signalantes</th><th>Stock faible</th><th>Rupture</th></tr></thead>
            <tbody>{rows.map((row, index) => <tr key={`${row.territoryCode}-${row.medicationSystem}-${row.medicationCode}-${index}`}>
              <td><strong>{row.territoryName}</strong><small>{row.level}</small></td>
              <td><code>{row.territoryCode}</code></td><td>{row.parentTerritoryCode || '—'}</td>
              <td><small>{row.medicationSystem}</small><code>{row.medicationCode}</code></td>
              <td>{number.format(row.reportingPharmacyCount)}</td><td>{number.format(row.lowStockPharmacyCount)}</td><td>{number.format(row.outOfStockPharmacyCount)}</td>
            </tr>)}</tbody>
          </table></div> : <p className="feedback">Aucun signalement actif ne correspond à ces filtres.</p>}
        </div>
      </section>
    </>}
  </AdminLayout>;
}
