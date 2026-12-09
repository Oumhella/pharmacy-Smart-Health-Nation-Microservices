import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Archive, Database, Lock, RefreshCw, Upload } from 'lucide-react';
import { useAuth } from '../../../shared/auth/AuthContext';
import { s2Api } from '../api/s2Api';
import type { TestSetItem } from '../types';
import { describeApiError, formatDateTime } from '../utils/formatters';

export function TestSetsPage() {
  const { token } = useAuth();

  const [activeOnly, setActiveOnly] = useState(false);
  const [items, setItems] = useState<TestSetItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Upload state
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [taskType, setTaskType] = useState('binary-classification');
  const [recordCount, setRecordCount] = useState('100');
  const [subgroupsText, setSubgroupsText] = useState('sex, age_band');
  const [file, setFile] = useState<File | null>(null);
  const [fileInputKey, setFileInputKey] = useState(0);
  const [uploading, setUploading] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  const [confirmRetireId, setConfirmRetireId] = useState<string | null>(null);
  const [retiringId, setRetiringId] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      const list = await s2Api.listTestSets(activeOnly, token);
      setItems(list);
    } catch (err) {
      setError(describeApiError(err, 'Impossible de charger les jeux de test scellés.'));
    } finally {
      setLoading(false);
    }
  }, [token, activeOnly]);

  useEffect(() => {
    void load();
  }, [load]);

  async function handleUpload(e: FormEvent) {
    e.preventDefault();
    if (!token || !file) return;
    setActionError(null);
    setActionSuccess(null);

    const parsedCount = Number.parseInt(recordCount, 10);
    if (!Number.isFinite(parsedCount) || parsedCount <= 0) {
      setActionError("Le nombre d'échantillons doit être un entier positif.");
      return;
    }

    const subgroupAttributes = subgroupsText
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

    setUploading(true);
    try {
      const created = await s2Api.uploadTestSet(
        {
          file,
          name,
          description,
          taskType,
          recordCount: parsedCount,
          subgroupAttributes,
        },
        token,
      );
      setName('');
      setDescription('');
      setFile(null);
      setFileInputKey((k) => k + 1);
      setActionSuccess(`Jeu scellé « ${created.name} » enregistré (${created.recordCount} échantillons).`);
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Échec du téléversement du jeu scellé.'));
    } finally {
      setUploading(false);
    }
  }

  async function handleRetire(id: string, tsName: string) {
    if (!token) return;
    setActionError(null);
    setActionSuccess(null);
    setRetiringId(id);
    try {
      await s2Api.retireTestSet(id, token);
      setConfirmRetireId(null);
      setActionSuccess(`Jeu « ${tsName} » retiré (ne peut plus être sélectionné pour de nouvelles évaluations).`);
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de retirer ce jeu de test.'));
    } finally {
      setRetiringId(null);
    }
  }

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>Jeux de test scellés</h1>
          <p className="page-subtitle">
            Gestion des jeux de référence privés utilisés lors des évaluations de certification DM-IA.
          </p>
        </div>
        <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
          <RefreshCw size={15} />
          Actualiser
        </button>
      </div>

      <div className="info-banner" style={{ marginBottom: 0 }}>
        <Lock size={15} style={{ verticalAlign: 'text-bottom', marginRight: 6 }} />
        Seules les métadonnées sont exposées : le contenu des jeux de test scellés reste strictement privé dans le bucket{' '}
        <code>TEST_SETS</code>.
      </div>

      {actionError && <div className="error-banner" style={{ marginBottom: 0 }}>{actionError}</div>}
      {actionSuccess && <div className="success-banner" style={{ marginBottom: 0 }}>{actionSuccess}</div>}

      <section className="card stack">
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
          <Database size={18} color="var(--teal)" />
          <h2 style={{ fontSize: '1.05rem' }}>Enregistrer un jeu de test scellé</h2>
        </div>

        <form className="stack" onSubmit={handleUpload}>
          <div className="grid-3">
            <div className="field">
              <label htmlFor="ts-name">Nom du jeu</label>
              <input
                id="ts-name"
                type="text"
                className="text-input"
                placeholder="Ex. Rétinopathie CHU T4-2026"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="ts-task">Type de tâche</label>
              <input
                id="ts-task"
                type="text"
                className="text-input"
                placeholder="binary-classification"
                value={taskType}
                onChange={(e) => setTaskType(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="ts-count">Nombre d&apos;échantillons</label>
              <input
                id="ts-count"
                type="number"
                min={1}
                className="text-input"
                value={recordCount}
                onChange={(e) => setRecordCount(e.target.value)}
                required
              />
            </div>
          </div>

          <div className="grid-2">
            <div className="field">
              <label htmlFor="ts-subgroups">Attributs de sous-groupes (séparés par virgule)</label>
              <input
                id="ts-subgroups"
                type="text"
                className="text-input"
                placeholder="sex, age_band"
                value={subgroupsText}
                onChange={(e) => setSubgroupsText(e.target.value)}
              />
            </div>

            <div className="field">
              <label htmlFor="ts-file">Fichier du jeu scellé (CSV, JSON)</label>
              <input
                key={fileInputKey}
                id="ts-file"
                type="file"
                className="text-input"
                onChange={(e) => setFile(e.target.files?.[0] ?? null)}
              />
            </div>
          </div>

          <div className="field">
            <label htmlFor="ts-desc">Description (optionnelle)</label>
            <input
              id="ts-desc"
              type="text"
              className="text-input"
              placeholder="Protocole clinique, période de collecte, critères d'inclusion..."
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>

          <div>
            <button type="submit" className="btn btn-primary" disabled={uploading || !file || !name.trim()}>
              <Upload size={15} />
              {uploading ? 'Scellement en cours...' : 'Déposer le jeu scellé'}
            </button>
          </div>
        </form>
      </section>

      <section className="card stack">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
          <h2 style={{ fontSize: '1.05rem' }}>Catalogue des jeux de test ({items.length})</h2>
          <label style={{ display: 'inline-flex', alignItems: 'center', gap: '0.45rem', fontSize: '0.86rem', cursor: 'pointer' }}>
            <input
              type="checkbox"
              checked={activeOnly}
              onChange={(e) => setActiveOnly(e.target.checked)}
            />
            Actifs uniquement
          </label>
        </div>

        {error && <div className="error-banner">{error}</div>}

        {loading && items.length === 0 ? (
          <div className="empty-state">Chargement des jeux de test...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">Aucun jeu de test scellé enregistré.</div>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Nom</th>
                  <th>Tâche</th>
                  <th>Échantillons</th>
                  <th>Sous-groupes</th>
                  <th>SHA-256</th>
                  <th>Statut</th>
                  <th>Créé le</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {items.map((ts) => (
                  <tr key={ts.id}>
                    <td>
                      <strong>{ts.name}</strong>
                      {ts.description && (
                        <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>{ts.description}</div>
                      )}
                    </td>
                    <td>
                      <code>{ts.taskType}</code>
                    </td>
                    <td>{ts.recordCount}</td>
                    <td>
                      {ts.subgroupAttributes.length > 0 ? ts.subgroupAttributes.join(', ') : '—'}
                    </td>
                    <td>
                      <code title={ts.sha256}>{ts.sha256.slice(0, 12)}…</code>
                    </td>
                    <td>
                      {ts.retiredAt ? (
                        <span className="badge badge-neutral" title={formatDateTime(ts.retiredAt)}>
                          RETIRÉ
                        </span>
                      ) : (
                        <span className="badge badge-success">ACTIF</span>
                      )}
                    </td>
                    <td>{formatDateTime(ts.createdAt)}</td>
                    <td>
                      {!ts.retiredAt &&
                        (confirmRetireId === ts.id ? (
                          <div style={{ display: 'flex', gap: '0.35rem', alignItems: 'center' }}>
                            <button
                              type="button"
                              className="btn btn-sm btn-danger"
                              disabled={retiringId === ts.id}
                              onClick={() => void handleRetire(ts.id, ts.name)}
                            >
                              {retiringId === ts.id ? 'Retrait...' : 'Confirmer'}
                            </button>
                            <button
                              type="button"
                              className="btn btn-sm"
                              disabled={retiringId === ts.id}
                              onClick={() => setConfirmRetireId(null)}
                            >
                              Annuler
                            </button>
                          </div>
                        ) : (
                          <button
                            type="button"
                            className="btn btn-sm btn-danger"
                            onClick={() => setConfirmRetireId(ts.id)}
                          >
                            <Archive size={14} />
                            Retirer
                          </button>
                        ))}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
