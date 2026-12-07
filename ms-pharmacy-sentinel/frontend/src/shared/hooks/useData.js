import { useEffect, useState } from 'react';
import { request } from '../api/request';

export default function useData(path, token, office) {
  const [result, setResult] = useState(null);
  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    request(path, { token, signal: controller.signal, headers: office ? { 'X-Pharmacy-Code': office } : undefined })
      .then((data) => {
        if (!controller.signal.aborted) setResult({ path, token, office, state: { data } });
      })
      .catch((error) => {
        if (!controller.signal.aborted) setResult({ path, token, office, state: { error: error.message } });
      });
    return () => controller.abort();
  }, [path, token, office]);
  return result && result.path === path && result.token === token && result.office === office ? result.state : { loading: Boolean(path) };
}
