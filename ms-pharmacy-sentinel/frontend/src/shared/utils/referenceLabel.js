const names = new Map([['urn:ma:amm','AMM'], ['urn:ma:dmp','DMP'], ['urn:pharmacy:demo','Démo'], ['urn:demo:medications','Démo']]);
export const systemLabel = value => names.get(value) || (value?.startsWith('urn:') ? value.split(':').filter(Boolean).at(-1) : value);
