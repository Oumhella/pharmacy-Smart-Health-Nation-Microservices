/** Outils des tests du mode réel : faux jeton G1 (UTF-8, comme un vrai JWT) et session ouverte. */
export function jetonDeTest(claims: Record<string, unknown>) {
  const b64 = (o: unknown) =>
    btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(o)))).replace(/=+$/, "").replace(/\+/g, "-").replace(/\//g, "_");
  return `${b64({ alg: "RS256" })}.${b64(claims)}.signature`;
}

export function seance(acces = "jeton-1", refresh = "rafraichir-1") {
  sessionStorage.setItem("macert.session", JSON.stringify({ accessToken: acces, refreshToken: refresh, expireLe: Date.now() + 600_000 }));
}
