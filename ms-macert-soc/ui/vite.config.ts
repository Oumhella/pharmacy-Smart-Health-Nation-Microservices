import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";

// Mode maquette (défaut) : aucune requête, données simulées (src/data.ts).
// Mode réel (VITE_MODE_API=reel) : les appels /api/v1/macert et l'échange du jeton (/oauth2/token,
// /oauth2/revoke) passent par la gateway G1 (port 8080), qui transmet à S3 et à ms-identite-ins.
const gateway = process.env.VITE_GATEWAY_URL || "http://localhost:8080";

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5176,
    proxy: {
      "/api/v1/macert": { target: gateway, changeOrigin: true },
      "/oauth2/token": { target: gateway, changeOrigin: true },
      "/oauth2/revoke": { target: gateway, changeOrigin: true },
    },
  },
  test: {
    environment: "jsdom",
    // Le parcours de tous les incidents et onglets dépasse 5 s quand les tests tournent en parallèle.
    testTimeout: 20000,
    globals: true,
  },
});
