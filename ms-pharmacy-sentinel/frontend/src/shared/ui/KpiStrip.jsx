import React from 'react';

const number = new Intl.NumberFormat('fr-MA');
export default function KpiStrip({ items, selected, onSelect }) {
  if (!items.length) return null;
  if (onSelect) return <div className="registry-kpis stock-kpi-filters" role="group" aria-label="Filtrer par disponibilité" style={{ "--kpi-count": items.length }}>
    {items.map(([label, value, key]) => <button key={key} type="button" aria-pressed={selected === key} onClick={() => onSelect(key)}><strong>{number.format(value)}</strong><span>{label}</span></button>)}
  </div>;
  return <dl className="registry-kpis" style={{ '--kpi-count': items.length }}>
    {items.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{number.format(value)}</dd></div>)}
  </dl>;
}
