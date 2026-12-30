import { COLOURS } from "@/theme";

/** How wide the code is in pixels when it is saved or printed. */
const SIZE = 1200;
/** Empty space around it, in modules: a phone needs it to find the code. */
const QUIET = 3;

/**
 * A QR code in Hidaa's look: joined, rounded modules, corners in the accent colour and the mark in the middle. The one
 * place a code is drawn: the sign, its download and the pictures to post. The mark covers about 3% of it, well within the
 * 15% that level M puts right; a higher level would make the modules smaller, and harder to read from a car.
 */
export async function qrImage(text: string): Promise<string> {
  const { create } = await import("qrcode");
  const { modules } = create(text, { errorCorrectionLevel: "M" });
  const n = modules.size, u = SIZE / (n + QUIET * 2), canvas = document.createElement("canvas");
  canvas.width = canvas.height = SIZE;
  const c = canvas.getContext("2d");
  if (!c) throw new Error("no canvas");
  const at = (i: number) => (i + QUIET) * u;
  const box = (x: number, y: number, size: number, radius: number, colour: string) => {
    c.fillStyle = colour;
    c.beginPath();
    c.roundRect(at(x), at(y), size * u, size * u, radius * u);
    c.fill();
  };

  c.fillStyle = "#fff";
  c.beginPath();
  c.roundRect(0, 0, SIZE, SIZE, SIZE * 0.07);
  c.fill();

  // The middle square the mark stands in, an odd number of modules so it is centred.
  const hole = Math.floor(n * 0.2 / 2) * 2 + 1, from = (n - hole) / 2, to = from + hole;
  const inHole = (r: number, col: number) => r >= from && r < to && col >= from && col < to;
  const inCorner = (r: number, col: number) => (r < 7 && (col < 7 || col >= n - 7)) || (r >= n - 7 && col < 7);
  const dark = (r: number, col: number) => r >= 0 && col >= 0 && r < n && col < n && !inHole(r, col) && !inCorner(r, col) && Boolean(modules.get(r, col));
  c.fillStyle = COLOURS.dark;
  for (let r = 0; r < n; r++) {
    for (let col = 0; col < n; col++) {
      if (!dark(r, col)) continue;
      const up = dark(r - 1, col), down = dark(r + 1, col), left = dark(r, col - 1), right = dark(r, col + 1), round = u / 2;
      // A hair wider than its square, so joined modules leave no line between them.
      c.beginPath();
      c.roundRect(at(col) - 0.4, at(r) - 0.4, u + 0.8, u + 0.8, [up || left ? 0 : round, up || right ? 0 : round, down || right ? 0 : round, down || left ? 0 : round]);
      c.fill();
    }
  }
  for (const [x, y] of [[0, 0], [n - 7, 0], [0, n - 7]]) {
    box(x, y, 7, 1.5, COLOURS.dark);
    box(x + 1, y + 1, 5, 0.8, "#fff");
    box(x + 2, y + 2, 3, 0.6, COLOURS.accent);
  }
  mark(c, SIZE / 2, SIZE / 2, hole * 0.92 * u);
  return canvas.toDataURL("image/png");
}

/** Hidaa's mark (components/Logo.tsx), centred. */
function mark(c: CanvasRenderingContext2D, x: number, y: number, width: number) {
  const k = width / 64;
  for (const [cx, cy, r, colour] of [[12, 44, 8, COLOURS.dark], [32, 44, 8, COLOURS.dark], [52, 24, 9, COLOURS.accent]] as const) {
    c.fillStyle = colour;
    c.beginPath();
    c.arc(x + (cx - 32.5) * k, y + (cy - 33.5) * k, r * k, 0, Math.PI * 2);
    c.fill();
  }
}
