/**
 * «أرسل إلى حداء»: a bookmark the office clicks while its ad is open on Aqar in its own browser. Aqar's Cloudflare
 * refuses Hidaa's server, but the office's browser already has the page, so the bookmark reads what is on screen
 * and the ad's own record that Aqar ships inside the page (its license, expiry, map pin and every photo). It then
 * opens Hidaa's /import-ad with all of that compressed in the address fragment (#…), which never leaves the
 * browser, and the listings page turns it into a draft the office reviews.
 *
 * Photos: Aqar's image host lets Aqar's own page read the files but not Hidaa's, so the bookmark reads them there,
 * scales them down, converts them to JPEG (the format WhatsApp takes) and hands them to the Hidaa tab with
 * postMessage once it says it is ready. They are uploaded with the listing when the office saves it.
 */

/** What the bookmark read from the ad's own record on Aqar, when it found it. */
export type AdFacts = { license?: string; licenseEnd?: string; latitude?: number; longitude?: number };

/** `version` 2 reads the ad's record; a bookmark added before that sends 1 and should be added again. */
export type AdPayload = { url?: string; text: string; photos: string[]; facts?: AdFacts; version: number };

/** The bookmark's own version: raise it when SOURCE changes in a way old bookmarks miss. */
export const BOOKMARK_VERSION = 2;

/** Most photos a listing keeps (the server's limit too). */
export const MAX_LISTING_PHOTOS = 20;

export const PENDING_AD_KEY = "hidaa_ad_import";

/**
 * The ad's photo files from the bookmark. Kept in memory, not storage: the trip from /import-ad to the listings
 * page (and a sign-in in between) is client-side navigation, so this survives it; a full reload drops it and the
 * draft falls back to the photo addresses.
 */
let pendingPhotos: Blob[] = [];
export function setPendingPhotos(files: Blob[]) {
  pendingPhotos = files;
}
export function takePendingPhotos(): Blob[] {
  const out = pendingPhotos;
  pendingPhotos = [];
  return out;
}

const AQAR_ORIGIN = /^https:\/\/([a-z0-9-]+\.)*aqar\.fm$/i;
const MAX_PHOTOS = MAX_LISTING_PHOTOS;
const MAX_PHOTO_BYTES = 5 * 1024 * 1024;

/**
 * Asks the Aqar tab that opened this one for the ad's photo files and waits for them (up to `ms`). Only accepts
 * JPEG blobs from an aqar.fm page, 20 at most, each under 5 MB.
 */
export function receivePhotos(ms = 20000): Promise<Blob[]> {
  const opener = typeof window === "undefined" ? null : window.opener as Window | null;
  if (!opener) return Promise.resolve([]);
  return new Promise((resolve) => {
    const done = (files: Blob[]) => {
      window.removeEventListener("message", onMessage);
      clearTimeout(timer);
      resolve(files);
    };
    const onMessage = (e: MessageEvent) => {
      if (!AQAR_ORIGIN.test(e.origin) || !e.data || e.data.hidaa !== "photos" || !Array.isArray(e.data.files)) return;
      done((e.data.files as unknown[])
        .filter((f): f is Blob => f instanceof Blob && f.type === "image/jpeg" && f.size > 0 && f.size <= MAX_PHOTO_BYTES)
        .slice(0, MAX_PHOTOS));
    };
    const timer = setTimeout(() => done([]), ms);
    window.addEventListener("message", onMessage);
    // The ready signal carries nothing; the files come back only to this page's origin.
    opener.postMessage({ hidaa: "ready" }, "*");
  });
}

/**
 * The bookmark's code. Plain ES2017 so it runs as written in any current browser; HIDAA_ORIGIN is replaced with the
 * portal's address when the button is drawn. It opens the Hidaa tab first, while the click still counts as the
 * person's own, so the browser does not block it as a pop-up.
 *
 * Aqar builds its pages with Next.js and ships each ad's record in the page's inline `self.__next_f.push([1,"…"])`
 * scripts. The bookmark joins those strings, finds the object whose `id` is the ad number at the end of the address,
 * and reads `ad_license_number`, `extended_details.end_date`, `location` and `imgs` from it (the page's other images
 * include similar ads' photos, so they are used only when the record is not found). The full record is the one with
 * `extended_details`; similar ads appear as short cards without it. Moving between ads inside Aqar keeps the first
 * page's scripts, where the current ad is at best such a card, so then it loads the current address once (the
 * office's own browser, the page it is already on) and reads the full record from that.
 */
const SOURCE = String.raw`(async function () {
  var H = "HIDAA_ORIGIN", V = BOOKMARK_V, MAXP = MAX_P;
  if (!/(^|\.)aqar\.fm$/.test(location.hostname)) {
    alert("افتح صفحة إعلانك على موقع عقار أولاً، ثم اضغط «أرسل إلى حداء».");
    return;
  }
  var w = window.open("about:blank", "_blank");
  function all(s, d) { return Array.prototype.slice.call((d || document).querySelectorAll(s)); }
  function rsc(d) {
    var out = "";
    all("script:not([src])", d).forEach(function (s) {
      var t = s.textContent || "";
      if (t.indexOf("__next_f") < 0) return;
      var m = t.match(/\.push\((\[[\s\S]*\])\)\s*;?\s*$/);
      if (!m) return;
      try { var a = JSON.parse(m[1]); if (typeof a[1] === "string") out += a[1]; } catch (e) {}
    });
    return out;
  }
  function objAt(s, i) {
    var d = 0, q = false;
    for (var j = i; j < s.length; j++) {
      var c = s[j];
      if (q) { if (c === "\\") j++; else if (c === '"') q = false; continue; }
      if (c === '"') q = true;
      else if (c === "{") d++;
      else if (c === "}") { d--; if (!d) { try { return JSON.parse(s.slice(i, j + 1)); } catch (e) { return null; } } }
    }
    return null;
  }
  function findAd(s, id, full) {
    var re = new RegExp('"id":' + id + "[,}]", "g"), m;
    while ((m = re.exec(s))) {
      var k = m.index;
      for (var n = 0; n < 4; n++) {
        k = s.lastIndexOf("{", k - 1);
        if (k < 0) break;
        var o = objAt(s, k);
        if (o && String(o.id) === id && (full ? o.extended_details : o.imgs || o.location)) return o;
      }
    }
    return null;
  }
  var idm = decodeURIComponent(location.pathname).match(/-(\d{4,})\/?$/), adId = idm ? idm[1] : "", ad = null;
  if (adId) {
    ad = findAd(rsc(document), adId, true);
    if (!ad) {
      try {
        var fresh = rsc(new DOMParser().parseFromString(await (await fetch(location.href, { credentials: "include" })).text(), "text/html"));
        ad = findAd(fresh, adId, true) || findAd(fresh, adId, false);
      } catch (e) {}
    }
    if (!ad) ad = findAd(rsc(document), adId, false);
  }
  var facts = {}, lines = [];
  if (ad) {
    var ed = ad.extended_details || {}, loc = ad.location || {};
    if (/^7\d{9}$/.test(String(ad.ad_license_number || ""))) { facts.license = String(ad.ad_license_number); lines.push("رقم ترخيص الإعلان: " + facts.license); }
    if (ed.end_date) { facts.licenseEnd = String(ed.end_date); lines.push("تاريخ انتهاء الترخيص: " + facts.licenseEnd); }
    if (typeof loc.lat === "number" && typeof loc.lng === "number") { facts.latitude = loc.lat; facts.longitude = loc.lng; lines.push("الموقع (إحداثيات): " + loc.lat + ", " + loc.lng); }
    if (ad.title) lines.push("العنوان: " + ad.title);
    if (ad.district) lines.push("الحي: " + ad.district);
    if (ad.address) lines.push("العنوان التفصيلي: " + ad.address);
    if (ad.price) lines.push("السعر: " + ad.price + " ريال");
    if (ad.area) lines.push("المساحة: " + ad.area + " م²");
    if (ad.beds) lines.push("الغرف: " + ad.beds);
    if (ad.content) lines.push("الوصف: " + ad.content);
  }
  var meta = all('meta[property="og:title"],meta[property="og:description"],meta[name="description"]').map(function (m) { return m.content || ""; }).join("\n");
  var near = [];
  if (!ad) {
    var raw = all('script[type="application/ld+json"]').map(function (s) { return s.textContent; }).join("\n").replace(/\\\//g, "/");
    var re = /ترخيص|رخصة الإعلان|license|advertis|rega|انتهاء|expir|end_?date|endDate/gi, m;
    while ((m = re.exec(raw)) && near.length < 40) near.push(raw.slice(m.index, m.index + 200));
  }
  var text = [lines.join("\n"), document.title, meta, near.join("\n"), document.body ? document.body.innerText : ""].join("\n").slice(0, 30000);
  var pre = "", best = 0;
  all("img").forEach(function (i) {
    var u = i.currentSrc || i.src || "", k = u.indexOf("/props/");
    if (k < 0 || !/^https:\/\/([^/]+\.)?aqar\.fm\//.test(u)) return;
    var sz = u.slice(0, k).match(/(\d+)x\d+$/), wd = sz ? +sz[1] : 1;
    if (wd > best) { best = wd; pre = u.slice(0, k + 7); }
  });
  if (!pre) pre = "https://images.aqar.fm/webp/750x0/props/";
  var own = ad && Array.isArray(ad.imgs) && ad.imgs.length ? ad.imgs.map(function (f) { return pre + f; }) : null;
  var found = own || all('meta[property="og:image"]').map(function (x) { return x.content; })
    .concat(all("img").map(function (i) { return i.currentSrc || i.src; }));
  var photos = [], seen = {};
  found.forEach(function (u) {
    if (!u || !/^https:\/\/([^/]+\.)?aqar\.fm\/.*\/props\//.test(u) || photos.length >= MAXP) return;
    var key = u.split("/props/")[1].split("?")[0].replace(/\.\w+$/, "");
    if (!seen[key]) { seen[key] = 1; photos.push(u); }
  });
  var files = null, target = null;
  function hand() { if (files && target) target.postMessage({ hidaa: "photos", files: files }, H); }
  window.addEventListener("message", function (e) {
    if (e.origin === H && e.data && e.data.hidaa === "ready") { target = e.source; hand(); }
  });
  function jpeg(b) {
    return createImageBitmap(b).then(function (img) {
      var s = Math.min(1, 1600 / Math.max(img.width, img.height)), c = document.createElement("canvas");
      c.width = Math.round(img.width * s); c.height = Math.round(img.height * s);
      c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
      return new Promise(function (res) { c.toBlob(res, "image/jpeg", 0.85); });
    });
  }
  Promise.all(photos.map(function (u) {
    return fetch(u, { mode: "cors", credentials: "omit" }).then(function (r) { return r.ok ? r.blob() : null; })
      .then(function (b) { return b ? jpeg(b) : null; }).catch(function () { return null; });
  })).then(function (list) { files = list.filter(function (x) { return !!x; }); hand(); });
  function go(frag) { var u = H + "/import-ad#" + frag; if (w) w.location.href = u; else location.href = u; }
  var json = JSON.stringify({ v: V, url: location.href, text: text, photos: photos, facts: facts });
  try {
    var stream = new Blob([json]).stream().pipeThrough(new CompressionStream("deflate-raw"));
    var bytes = new Uint8Array(await new Response(stream).arrayBuffer()), bin = "";
    for (var i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    go("z" + btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, ""));
  } catch (e) {
    go("j" + encodeURIComponent(JSON.stringify({ v: V, url: location.href, text: text.slice(0, 6000), photos: photos, facts: facts })));
  }
})();`;

/** The bookmark's address for this portal. */
export function bookmarkletHref(origin: string): string {
  const code = SOURCE.replace("HIDAA_ORIGIN", origin).replace("BOOKMARK_V", String(BOOKMARK_VERSION))
    .replace("MAX_P", String(MAX_LISTING_PHOTOS));
  return "javascript:" + encodeURIComponent(code.replace(/\n\s*/g, " "));
}

/** Reads what the bookmark put after the # (compressed "z…" or plain "j…"); null when it isn't one. */
export async function decodeAdPayload(fragment: string): Promise<AdPayload | null> {
  try {
    let json: string;
    if (fragment.startsWith("z")) {
      const b64 = fragment.slice(1).replace(/-/g, "+").replace(/_/g, "/");
      const bin = atob(b64 + "=".repeat((4 - (b64.length % 4)) % 4));
      const bytes = Uint8Array.from(bin, (c) => c.charCodeAt(0));
      const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream("deflate-raw"));
      json = await new Response(stream).text();
    } else if (fragment.startsWith("j")) {
      json = decodeURIComponent(fragment.slice(1));
    } else {
      return null;
    }
    const p = JSON.parse(json) as { v?: unknown; url?: unknown; text?: unknown; photos?: unknown; facts?: unknown };
    if (typeof p.text !== "string") return null;
    return {
      url: typeof p.url === "string" ? p.url : undefined,
      text: p.text.slice(0, 30000),
      photos: Array.isArray(p.photos) ? p.photos.filter((x): x is string => typeof x === "string").slice(0, 60) : [],
      facts: readFacts(p.facts),
      version: typeof p.v === "number" ? p.v : 1,
    };
  } catch {
    return null;
  }
}

/** Keeps only well-formed facts: a license of 10 digits starting with 7, a short date, coordinates inside Saudi Arabia. */
export function readFacts(raw: unknown): AdFacts | undefined {
  if (!raw || typeof raw !== "object") return undefined;
  const r = raw as Record<string, unknown>;
  const out: AdFacts = {};
  if (typeof r.license === "string" && /^7\d{9}$/.test(r.license)) out.license = r.license;
  if (typeof r.licenseEnd === "string" && r.licenseEnd.length <= 20) out.licenseEnd = r.licenseEnd;
  if (typeof r.latitude === "number" && typeof r.longitude === "number"
      && r.latitude > 15 && r.latitude < 33 && r.longitude > 34 && r.longitude < 56) {
    out.latitude = r.latitude;
    out.longitude = r.longitude;
  }
  return Object.keys(out).length ? out : undefined;
}
