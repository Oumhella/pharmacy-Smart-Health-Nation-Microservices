import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// Port 5174: g1-portal-ui uses 5173, and http://localhost:5174/auth/callback is the return URL
// registered for the "g1-portal" login client in ms-identite-ins (dev profile).
export default defineConfig({
  plugins: [react()],
  server: { port: 5174, strictPort: true },
  preview: { port: 5174, strictPort: true },
});
