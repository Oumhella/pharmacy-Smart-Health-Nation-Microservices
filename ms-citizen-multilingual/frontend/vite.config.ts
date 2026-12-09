import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig(({ mode }) => {
  // Default: straight to FastAPI. Set CITIZEN_PROXY_TARGET=http://localhost:8080 to
  // exercise the same frontend through the API Gateway.
  const env = loadEnv(mode, ".", "CITIZEN_");
  const frontendPort = Number(env.CITIZEN_FRONTEND_PORT || 80);
  return {
    plugins: [react()],
    server: {
      port: frontendPort,
      strictPort: true,
      proxy: {
        "/api": env.CITIZEN_PROXY_TARGET || "http://localhost:8005"
      }
    }
  };
});
