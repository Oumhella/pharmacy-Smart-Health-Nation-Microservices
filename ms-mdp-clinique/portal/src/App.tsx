import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Activity } from 'lucide-react';
import { Navbar } from './components/Navbar';
import { DossierPage } from './pages/DossierPage';
import { ConsentPage } from './pages/ConsentPage';

export function App() {
  return (
    <BrowserRouter>
      <div className="app-root">
        <Navbar />

        <main className="main-content">
          <Routes>
            <Route path="/dossier" element={<DossierPage />} />
            <Route path="/consent" element={<ConsentPage />} />
            <Route path="*" element={<Navigate to="/dossier" replace />} />
          </Routes>
        </main>

        <footer className="footer">
          <div className="footer-brand">
            <Activity size={16} />
            <strong>Maroc Smart Health Nation 2030</strong>
            <span style={{ opacity: 0.5 }}>—</span>
            <span>Dossier Médical Partagé</span>
          </div>
          <div>Plateforme Nationale de Santé Numérique · Données sécurisées (Loi 09-08)</div>
        </footer>
      </div>
    </BrowserRouter>
  );
}

export default App;
