import { COLOURS as c } from "@/theme";

/** The logo on its dark square, as SVG. */
export const mark = (corner: number) => `<svg xmlns="http://www.w3.org/2000/svg" width="180" height="180" viewBox="0 0 64 64"><rect width="64" height="64" rx="${corner}" fill="${c.dark}"/>`
  + `<circle cx="17" cy="40" r="6.5" fill="#fff"/><circle cx="32" cy="40" r="6.5" fill="#fff"/><circle cx="47" cy="25" r="7.5" fill="${c.bright}"/></svg>`;

export const dataUrl = (svg: string) => `data:image/svg+xml;base64,${Buffer.from(svg).toString("base64")}`;
