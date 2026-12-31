// npm run words: every text the code hands to t(), t`` and tx(), against each language's list.
// Lists what a language is missing and what nothing uses any more, and fails when something is missing.
import fs from "node:fs";
import path from "node:path";
import ts from "typescript";

const root = path.resolve(import.meta.dirname, "../src"), used = new Map();
const files = (dir) => fs.readdirSync(dir, { withFileTypes: true }).flatMap((f) => (f.isDirectory() ? files(path.join(dir, f.name)) : /\.tsx?$/.test(f.name) ? [path.join(dir, f.name)] : []));
const parse = (file) => ts.createSourceFile(file, fs.readFileSync(file, "utf8"), ts.ScriptTarget.Latest, true, file.endsWith("x") ? ts.ScriptKind.TSX : ts.ScriptKind.TS);
const called = (e) => (ts.isPropertyAccessExpression(e) ? e.name.text : ts.isIdentifier(e) ? e.text : "");

for (const file of files(root)) {
  (function walk(n) {
    const add = (key) => /[\u0600-\u06FF]/.test(key) && used.set(key.trim(), path.relative(root, file));
    if (ts.isCallExpression(n) && /^(t|tx|tl)$/.test(called(n.expression)) && n.arguments[0]) {
      const first = n.arguments[0]; // or t(type ?? "عقار")
      for (const e of ts.isBinaryExpression(first) ? [first.right] : [first]) if (ts.isStringLiteralLike(e)) add(e.text);
    }
    if (ts.isCallExpression(n) && called(n.expression) === "txIn" && n.arguments[1] && ts.isStringLiteralLike(n.arguments[1])) add(n.arguments[1].text);
    if (ts.isTaggedTemplateExpression(n) && /^(t|tl)$/.test(called(n.tag))) {
      add(ts.isTemplateExpression(n.template) ? n.template.head.text + n.template.templateSpans.map((s, i) => `{${i}}${s.literal.text}`).join("") : n.template.text);
    }
    ts.forEachChild(n, walk);
  })(parse(file));
}

let missing = 0;
for (const file of files(path.join(root, "lang")).filter((f) => !/(index|ar)\.ts$/.test(f))) {
  const words = new Set(), data = new Set();
  (function walk(n) {
    if (ts.isPropertyAssignment(n) && ["words", "data"].includes(n.name.getText()) && ts.isObjectLiteralExpression(n.initializer)) {
      for (const p of n.initializer.properties) if (ts.isPropertyAssignment(p)) (n.name.getText() === "words" ? words : data).add(p.name.text);
    }
    ts.forEachChild(n, walk);
  })(parse(file));
  const lack = [...used].filter(([k]) => !words.has(k) && !data.has(k)), spare = [...words].filter((k) => !used.has(k));
  missing += lack.length;
  console.log(`${path.basename(file)}: ${words.size} texts, ${lack.length} missing, ${spare.length} unused`);
  for (const [k, where] of lack) console.log(`  missing  ${JSON.stringify(k)}  ${where}`);
  for (const k of spare) console.log(`  unused   ${JSON.stringify(k)}`);
}
process.exit(missing ? 1 : 0);
