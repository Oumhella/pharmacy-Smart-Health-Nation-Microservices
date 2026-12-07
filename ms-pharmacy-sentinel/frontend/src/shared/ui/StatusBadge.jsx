import React from 'react';

export default function StatusBadge({ enabled, positive, negative, tone, label }) {
  return <span className={`registry-badge${tone ? ' ' + tone : enabled ? ' positive' : ''}`}>
    <span aria-hidden="true" />{label ?? (enabled ? positive : negative)}
  </span>;
}
