import React, { useState } from 'react';
import AppHeader from '../../shared/layout/AppHeader';
import SidebarNav from '../../shared/layout/SidebarNav';
import PageBanner from '../../shared/layout/PageBanner';
import Button from '../../shared/ui/Button';
import Icon from '../../shared/ui/Icon';
import useData from '../../shared/hooks/useData';
import { getAccessToken, setDevToken } from '../../shared/auth/session';
import LoginButton from '../../shared/auth/LoginButton';
import StockRegister from './StockRegister';
import StockJournal from './StockJournal';
import PharmacistShortagesPage from '../safety/pages/PharmacistShortagesPage';
import PharmacovigilancePage from '../safety/pages/PharmacovigilancePage';
import '../../shared/styles/admin.css';
import './stocks.css';

const home = '/pharmacien';
const legacyShortages = home + '/ruptures';
const pharmacistShortages = home + '/securite-sanitaire/ruptures';
const pages = {
  [home]: ['Tableau de bord', 'Espace pharmacien', 'Accédez aux opérations de votre officine.', 'grid'],
  [home + '/stocks']: ['Stocks', 'Gestion du stock', 'Suivi des quantités disponibles et des mouvements de votre officine.', 'box'],
  [home + '/mouvements']: ['Mouvements', 'Historique des mouvements', 'Journal chronologique des entrées, sorties et corrections.', 'menu'],
  [pharmacistShortages]: ['Sécurité sanitaire', 'Mes ruptures', 'Déclarer et suivre les ruptures de médicaments de votre officine.', 'warning', 'Mes ruptures'],
  [home + '/securite-sanitaire/pharmacovigilance']: ['Sécurité sanitaire', 'Pharmacovigilance', 'Déclarer un effet indésirable et suivre son traitement.', 'shield', 'Pharmacovigilance'],
};

export default function StocksPage({ path }) {
  const pagePath = path === legacyShortages ? pharmacistShortages : path;
  const [token, setToken] = useState(getAccessToken);
  const [dark, setDark] = useState(() => localStorage.getItem('pharmacy-admin-theme') === 'dark');
  const [expanded, setExpanded] = useState(false);
  const offices = useData(token ? '/me/pharmacies' : null, token);
  const office = offices.data?.[0];
  const [section, title, subtitle] = pages[pagePath];

  function toggleTheme() {
    localStorage.setItem('pharmacy-admin-theme', dark ? 'light' : 'dark');
    setDark(!dark);
  }

  return <div className="admin-shell admin-shell-compact pharmacist-shell" data-theme={dark ? 'dark' : 'light'}>
    <AppHeader dark={dark} toggleTheme={toggleTheme} expanded={expanded} home={home} profileFallback="Pharmacien" profileDetail={office?.name}
      toggleNavigation={() => setExpanded(!expanded)} />
    <div className="admin-shell-body">
      <SidebarNav expanded={expanded} subtitle="Espace pharmacien" activePath={pagePath} groups={[
        ["Pilotage", [home]], ["Stock", [home + "/stocks", home + "/mouvements"]],
        ["Sécurité sanitaire", [pharmacistShortages, home + "/securite-sanitaire/pharmacovigilance"]],
      ].map(([label, links]) => [label, links.map(href => ({href, label: pages[href][4] || pages[href][0], icon: pages[href][3]}))])} />
      <div className="admin-workspace">
        <PageBanner title={title} subtitle={subtitle} section={section} home={home}
          detail={office && <p className="pharmacist-office-detail"><Icon name="shop" />{[office.name, office.code, office.city].filter(Boolean).join(" · ")}</p>} />
        <main className="admin-content pharmacist-workspace">
          {import.meta.env.DEV && (!token || offices.error) && <form className="registry-card stock-session"
            onSubmit={event => {
              event.preventDefault();
              const value = new FormData(event.currentTarget).get('accessToken').trim();
              if (value) { setDevToken(value); setToken(value); }
            }}>
            <label>Jeton PHARMACIEN de développement<input name="accessToken" type="password" required /></label>
            <Button type="submit" variant="primary">Ouvrir l’espace</Button>
          </form>}
          {!token && <div className="registry-card stock-session"><p>Connectez-vous avec un compte pharmacien.</p>
            <LoginButton returnTo={path} /></div>}
          {offices.loading && <p role="status">Chargement des officines…</p>}
          {offices.error && <div className="registry-card error" role="alert">
            <p>{offices.error}</p>
            {offices.error.includes('session a expiré') && <LoginButton returnTo={path}>Se reconnecter à G1</LoginButton>}
          </div>}
          {offices.data?.length === 0 && <div className="registry-card pharmacist-empty"><h2>Aucune officine ne vous est affectée.</h2><p>Contactez l’administration.</p></div>}
          {office && <>
            {path === home ? <div className="pharmacist-links">
              {Object.entries(pages).slice(1).map(([link, [, title, description, icon, navLabel]]) =>
                <a className="registry-card" key={link} href={link}><Icon name={icon} /><strong>{navLabel || title}</strong><small>{description}</small></a>)}
            </div> : pagePath.endsWith('/mouvements') ? <StockJournal key={office.code} office={office} token={token} />
              : pagePath === pharmacistShortages ? <PharmacistShortagesPage key={office.code} office={office} token={token} />
              : pagePath === home + '/securite-sanitaire/pharmacovigilance' ? <PharmacovigilancePage key={office.code} office={office} token={token} />
              : <StockRegister key={office.code} office={office} token={token} />}
          </>}
        </main>
      </div>
    </div>
  </div>;
}

export function isPharmacistPage(path) {
  return Object.hasOwn(pages, path) || path === legacyShortages;
}
