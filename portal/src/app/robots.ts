import type { MetadataRoute } from "next";

const SITE = "https://hidaaco.com";

/** Search engines read the public pages; the office's portal, the consoles and the API stay out of their index. */
export default function robots(): MetadataRoute.Robots {
  return {
    rules: [{
      userAgent: "*",
      allow: "/",
      disallow: ["/api/", "/ops", "/partner", "/import-ad", "/receipt", "/reset", "/verify-email", "/confirm-email",
        "/dashboard", "/analytics", "/inbox", "/customers", "/handoffs", "/bookings", "/try", "/listings", "/marketers", "/knowledge",
        "/whatsapp", "/billing", "/settings", "/booking-settings", "/offers", "/rentals", "/commissions", "/o/", "/l/"],
    }],
    sitemap: `${SITE}/sitemap.xml`,
  };
}
