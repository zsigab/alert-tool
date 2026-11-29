import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

// The build writes into the Maven output folder. Spring Boot then serves the files from the jar.
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: "../target/classes/static",
    emptyOutDir: true,
  },
  server: {
    // Dev mode: send the API calls to the Spring Boot app.
    proxy: { "/api": "http://localhost:8080" },
  },
  test: {
    environment: "node",
  },
});
