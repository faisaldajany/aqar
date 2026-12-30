/** Where the public pages live for search engines, whichever of our addresses they were opened on. */
export const SITE = "https://hidaaco.com";

/**
 * The one address of a public page, and of the same page in the other language. The site answers on app.hidaaco.com too;
 * without this a search engine sees two copies and picks one itself.
 */
export function address(path: string, lang: "ar" | "en" = "ar", both = true) {
  const ar = lang === "ar" ? path : path.replace(/^\/en/, "") || "/", en = lang === "en" ? path : `/en${path === "/" ? "" : path}`;
  return { canonical: path, ...(both ? { languages: { ar, en, "x-default": ar } } : {}) };
}

/** Who Hidaa is and what it costs, in the form search engines read. */
export function aboutHidaa(lang: "ar" | "en", plans: { name: string; price: string }[]) {
  const description = lang === "ar" ? "وكيل آلي يرد على واتساب المكتب العقاري ويحجز المعاينات ويذكر المكتب بالعميل اللي طلب عقارا مثله"
    : "An AI agent that answers a real estate office's WhatsApp, books viewings and matches new properties to earlier requests";
  const org = { "@type": "Organization", "@id": `${SITE}/#org`, name: "حداء", alternateName: ["Hidaa", "Hidaaco"], url: SITE, logo: `${SITE}/apple-icon`,
    email: "support@hidaaco.com", sameAs: ["https://x.com/hidaaco"], areaServed: { "@type": "Country", name: "Saudi Arabia" } };
  return JSON.stringify({
    "@context": "https://schema.org",
    "@graph": [
      org,
      { "@type": "WebSite", "@id": `${SITE}/#site`, name: "حداء", alternateName: ["Hidaa", "hidaaco.com"], url: SITE, publisher: { "@id": org["@id"] } },
      { "@type": "SoftwareApplication", name: lang === "ar" ? "حداء" : "Hidaa", description, applicationCategory: "BusinessApplication", operatingSystem: "Web",
        publisher: { "@id": org["@id"] },
        offers: plans.map((p) => ({ "@type": "Offer", name: p.name, price: p.price, priceCurrency: "SAR" })) },
    ],
  }).replace(/</g, "\\u003c");
}
