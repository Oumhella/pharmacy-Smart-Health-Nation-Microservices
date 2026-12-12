import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5174,
    strictPort: true,
    proxy: {
      "/supervision": {
        target: "http://localhost:8006",
        changeOrigin: true,
      },
      "/quality": {
        target: "http://localhost:8006",
        changeOrigin: true,
      },
      "/stats": {
        target: "http://localhost:8006",
        changeOrigin: true,
      },
    },
  },
});
