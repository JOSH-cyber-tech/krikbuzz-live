// Copies the real mascot art from ../assets/mascot (untouched) and records what exists.
// Where art is missing, the app shows its ball icon for the batsman and leaves the bee out.
import { copyFileSync, existsSync, mkdirSync, readdirSync, writeFileSync } from "node:fs";
import { dirname, join, parse } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const source = join(root, "..", "assets", "mascot");
const target = join(root, "public", "mascot");
mkdirSync(target, { recursive: true });

const manifest = {};
if (existsSync(source)) {
  for (const file of readdirSync(source)) {
    const { name, ext } = parse(file);
    if (!["batsman", "bee"].includes(name) || ![".png", ".svg", ".webp"].includes(ext)) continue;
    copyFileSync(join(source, file), join(target, file));
    manifest[name] = `/mascot/${file}`;
  }
}
writeFileSync(join(root, "lib", "mascot-manifest.json"), JSON.stringify(manifest, null, 2) + "\n");
console.log("mascot art:", Object.keys(manifest).join(", ") || "none found, using the app icon");
