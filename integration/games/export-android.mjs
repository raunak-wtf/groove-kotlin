// Run after the production build. Only copy the public client and neutral guest shell.
import worker from "../.output/server/index.mjs";
import { mkdir, readdir, copyFile, writeFile } from "node:fs/promises";
import assert from "node:assert/strict";

const response = await worker.fetch(
  new Request("https://games.raunak.wtf/games/play?game=blockcraft", {
    headers: { accept: "text/html" },
  }),
  {},
  { waitUntil() {} },
);
assert.equal(response.status, 200);
const html = await response.text();
assert.match(html, /src="\/assets\/index-/);
assert.doesNotMatch(html, /fonts.googleapis.com|sb_secret_/);
const dest = ".output/android/arcade";
await mkdir(dest + "/assets", { recursive: true });
await writeFile(dest + "/play.html", html);
for (const file of await readdir(".output/public/assets")) {
  if (/^[\w.-]+\.(js|css|woff2)$/.test(file))
    await copyFile(".output/public/assets/" + file, dest + "/assets/" + file);
}
for (const font of ["quicksand", "space-grotesk"]) {
  await copyFile(
    "node_modules/@fontsource-variable/" + font + "/LICENSE",
    dest + "/" + font + "-LICENSE.txt",
  );
}
await copyFile(".output/public/.vite/license.md", dest + "/licenses.md");
