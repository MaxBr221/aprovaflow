import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const extRoot = path.resolve(import.meta.dirname, "..");

describe("contrato de empacotamento para Chrome Web Store", () => {
  it("declara optional_host_permissions no manifest sem pedir https://*/* obrigatório", () => {
    const manifestPath = path.join(extRoot, "public", "manifest.json");
    const manifest = JSON.parse(fs.readFileSync(manifestPath, "utf8")) as {
      manifest_version: number;
      host_permissions: string[];
      optional_host_permissions?: string[];
      permissions: string[];
    };

    expect(manifest.manifest_version).toBe(3);
    expect(manifest.host_permissions).toContain("https://www.tecconcursos.com.br/*");
    expect(manifest.host_permissions).toContain("https://www.qconcursos.com/*");
    expect(manifest.host_permissions).toContain("https://*.onrender.com/*");
    expect(manifest.host_permissions).not.toContain("https://*/*");
    expect(manifest.optional_host_permissions).toContain("https://*/*");
  });

  it("inclui script de empacotamento zip limpo e guia STORE_LISTING.md com justificativas", () => {
    const pkgPath = path.join(extRoot, "package.json");
    const pkg = JSON.parse(fs.readFileSync(pkgPath, "utf8")) as {
      scripts?: Record<string, string>;
    };

    expect(pkg.scripts?.package).toBeTruthy();
    expect(fs.existsSync(path.join(extRoot, "package.mjs"))).toBe(true);

    const listingPath = path.join(extRoot, "STORE_LISTING.md");
    expect(fs.existsSync(listingPath)).toBe(true);
    const listing = fs.readFileSync(listingPath, "utf8");
    expect(listing).toContain("activeTab");
    expect(listing).toContain("scripting");
    expect(listing).toContain("storage");
    expect(listing).toContain("optional_host_permissions");
  });
});
