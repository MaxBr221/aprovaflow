import { existsSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const FRONTEND_ROOT = import.meta.dirname;

function readPngDimensions(filePath: string): { width: number; height: number } {
  const buf = readFileSync(filePath);
  const pngMagic = "89504e470d0a1a0a";
  expect(buf.subarray(0, 8).toString("hex")).toBe(pngMagic);
  return {
    width: buf.readUInt32BE(16),
    height: buf.readUInt32BE(20),
  };
}

describe("Configuração PWA e ícones (DAS-05)", () => {
  it("possui ícones PNG (192x192, 512x512, 180x180) e SVG válidos em public/icons", () => {
    const svgPath = path.join(FRONTEND_ROOT, "public/icons/icon.svg");
    const png192Path = path.join(FRONTEND_ROOT, "public/icons/icon-192x192.png");
    const png512Path = path.join(FRONTEND_ROOT, "public/icons/icon-512x512.png");
    const applePath = path.join(FRONTEND_ROOT, "public/icons/apple-touch-icon.png");

    expect(existsSync(svgPath)).toBe(true);
    expect(existsSync(png192Path)).toBe(true);
    expect(existsSync(png512Path)).toBe(true);
    expect(existsSync(applePath)).toBe(true);

    expect(readPngDimensions(png192Path)).toEqual({ width: 192, height: 192 });
    expect(readPngDimensions(png512Path)).toEqual({ width: 512, height: 512 });
    expect(readPngDimensions(applePath)).toEqual({ width: 180, height: 180 });
  });

  it("referencia favicon e apple-touch-icon em index.html e ícones no vite.config.ts", () => {
    const indexHtml = readFileSync(path.join(FRONTEND_ROOT, "index.html"), "utf8");
    const viteConfig = readFileSync(path.join(FRONTEND_ROOT, "vite.config.ts"), "utf8");

    expect(indexHtml).toContain('rel="icon"');
    expect(indexHtml).toContain('rel="apple-touch-icon"');
    expect(viteConfig).toContain("/icons/icon-192x192.png");
    expect(viteConfig).toContain("/icons/icon-512x512.png");
    expect(viteConfig).toContain("maskable");
  });
});
