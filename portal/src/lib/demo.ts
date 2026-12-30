/**
 * The public demo («جرب حداء»): the real portal, with every call answered in the browser from sample data (demo-office.ts).
 * It is on for one browser tab, and only on the portal's own pages: signing up, signing in and the contact form always
 * reach the server, and opening any of them ends the demo.
 */
const KEY = "hidaa_demo";
const PORTAL = /^\/(dashboard|analytics|inbox|customers|handoffs|bookings|booking-settings|try|listings|marketers|knowledge|whatsapp|billing|settings|offers|marketing|partners|rentals|commissions)(\/|$)/;
let on = false; // for browsers that refuse storage

export function startDemo() {
  on = true;
  try { sessionStorage.setItem(KEY, "1"); } catch { /* stays on until the page is reloaded */ }
}

export function stopDemo() {
  on = false;
  try { sessionStorage.removeItem(KEY); } catch { /* nothing was stored */ }
}

export function demoOn(): boolean {
  if (typeof window === "undefined" || !PORTAL.test(window.location.pathname)) return false;
  try { return on || sessionStorage.getItem(KEY) === "1"; } catch { return on; }
}
