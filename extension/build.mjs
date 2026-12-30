import path from "node:path";
import { build } from "vite";

const rootDir = import.meta.dirname;

await build({
  root: rootDir,
  publicDir: "public",
  build: {
    outDir: "dist",
    emptyOutDir: true,
    rollupOptions: {
      input: {
        popup: path.resolve(rootDir, "popup.html"),
      },
    },
  },
});

await build({
  root: rootDir,
  publicDir: false,
  build: {
    outDir: "dist",
    emptyOutDir: false,
    lib: {
      entry: path.resolve(rootDir, "src/contentScript.ts"),
      name: "AprovaFlowContentScript",
      formats: ["iife"],
      fileName: () => "contentScript.js",
    },
  },
});
