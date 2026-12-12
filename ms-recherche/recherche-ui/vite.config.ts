import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// En dev, /api/v1/recherche est relayé vers ms-recherche (8007).
// En production, le frontend appelle l'API Gateway.
const rechercheTarget = process.env.VITE_RECHERCHE_URL || "http://localhost:8007";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5174,
    proxy: {
      "/api/v1/recherche": { target: rechercheTarget, changeOrigin: true },
    },
  },
});
