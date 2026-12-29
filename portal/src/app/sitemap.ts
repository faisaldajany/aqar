import type { MetadataRoute } from "next";

const SITE = "https://hidaaco.com";

/** The public pages, Arabic first with their English versions. */
export default function sitemap(): MetadataRoute.Sitemap {
  const pages: [string, number][] = [
    ["/", 1], ["/en", 0.8], ["/demo", 0.8], ["/signup", 0.8], ["/login", 0.4], ["/contact", 0.5],
    ["/privacy", 0.3], ["/terms", 0.3], ["/refund", 0.3], ["/en/privacy", 0.2], ["/en/terms", 0.2], ["/en/refund", 0.2],
  ];
  return pages.map(([path, priority]) => ({ url: `${SITE}${path === "/" ? "" : path}`, changeFrequency: "monthly", priority }));
}
