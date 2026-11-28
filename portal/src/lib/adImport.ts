/**
 * «أرسل إلى حداء»: a bookmark the office clicks while its ad is open on Aqar in its own browser. Aqar's Cloudflare
 * refuses Hidaa's server, but the office's browser already has the page, so the bookmark reads what is on screen:
 * the page text, the license data embedded in it, the address and the ad's photo addresses. It then opens Hidaa's
 * /import-ad with all of that compressed in the address fragment (#…), which never leaves the browser, and the
 * listings page turns it into a draft the office reviews.
 *
 * Photos: Aqar's image host lets Aqar's own page read the files but not Hidaa's, so the bookmark reads them there,
 * converts them to JPEG (the format WhatsApp takes) and hands them to the Hidaa tab with postMessage once it says
 * it is ready. They are uploaded with the listing when the office saves it.
 */

export type AdPayload = { url?: string; text: string; photos: string[] };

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
const MAX_PHOTOS = 10;
const MAX_PHOTO_BYTES = 5 * 1024 * 1024;

/**
 * Asks the Aqar tab that opened this one for the ad's photo files and waits for them (up to `ms`). Only accepts
 * JPEG blobs from an aqar.fm page, 10 at most, each under 5 MB.
 */
export function receivePhotos(ms = 12000): Promise<Blob[]> {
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
 */
const SOURCE = String.raw`(async function () {
  var H = "HIDAA_ORIGIN";
  if (!/(^|\.)aqar\.fm$/.test(location.hostname)) {
    alert("افتح صفحة إعلانك على موقع عقار أولاً، ثم اضغط «أرسل إلى حداء».");
    return;
  }
  var w = window.open("about:blank", "_blank");
  function all(s) { return Array.prototype.slice.call(document.querySelectorAll(s)); }
  var meta = all('meta[property="og:title"],meta[property="og:description"],meta[name="description"]').map(function (m) { return m.content || ""; }).join("\n");
  var nd = document.getElementById("__NEXT_DATA__");
  var raw = ((nd ? nd.textContent : "") + "\n" + all('script[type="application/ld+json"]').map(function (s) { return s.textContent; }).join("\n")).replace(/\\\//g, "/");
  var near = [], re = /ترخيص|رخصة الإعلان|license|advertis|rega|انتهاء|expir|end_?date|endDate/gi, m;
  while ((m = re.exec(raw)) && near.length < 40) near.push(raw.slice(m.index, m.index + 200));
  var text = [document.title, meta, near.join("\n"), document.body ? document.body.innerText : ""].join("\n").slice(0, 30000);
  var found = all('meta[property="og:image"]').map(function (x) { return x.content; })
    .concat(all("img").map(function (i) { return i.currentSrc || i.src; }))
    .concat(raw.match(/https:\/\/[^"'\s<>()]+?\.(?:jpe?g|png|webp)(?:\?[^"'\s<>()]*)?/gi) || []);
  var photos = [], seen = {};
  found.forEach(function (u) {
    if (!u || !/^https:\/\/([^/]+\.)?aqar\.fm\/.*\/props\//.test(u) || photos.length >= 10) return;
    var key = u.split("/props/")[1].split("?")[0];
    if (!seen[key]) { seen[key] = 1; photos.push(u); }
  });
  var files = null, target = null;
  function hand() { if (files && target) target.postMessage({ hidaa: "photos", files: files }, H); }
  window.addEventListener("message", function (e) {
    if (e.origin === H && e.data && e.data.hidaa === "ready") { target = e.source; hand(); }
  });
  function jpeg(b) {
    return createImageBitmap(b).then(function (img) {
      var c = document.createElement("canvas"); c.width = img.width; c.height = img.height;
      c.getContext("2d").drawImage(img, 0, 0);
      return new Promise(function (res) { c.toBlob(res, "image/jpeg", 0.9); });
    });
  }
  Promise.all(photos.map(function (u) {
    return fetch(u, { mode: "cors", credentials: "omit" }).then(function (r) { return r.ok ? r.blob() : null; })
      .then(function (b) { return b ? jpeg(b) : null; }).catch(function () { return null; });
  })).then(function (list) { files = list.filter(function (x) { return !!x; }); hand(); });
  function go(frag) { var u = H + "/import-ad#" + frag; if (w) w.location.href = u; else location.href = u; }
  var json = JSON.stringify({ v: 1, url: location.href, text: text, photos: photos });
  try {
    var stream = new Blob([json]).stream().pipeThrough(new CompressionStream("deflate-raw"));
    var bytes = new Uint8Array(await new Response(stream).arrayBuffer()), bin = "";
    for (var i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    go("z" + btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, ""));
  } catch (e) {
    go("j" + encodeURIComponent(JSON.stringify({ v: 1, url: location.href, text: text.slice(0, 6000), photos: photos.slice(0, 10) })));
  }
})();`;

/** The bookmark's address for this portal. */
export function bookmarkletHref(origin: string): string {
  return "javascript:" + encodeURIComponent(SOURCE.replace("HIDAA_ORIGIN", origin).replace(/\n\s*/g, " "));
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
    const p = JSON.parse(json) as { url?: unknown; text?: unknown; photos?: unknown };
    if (typeof p.text !== "string") return null;
    return {
      url: typeof p.url === "string" ? p.url : undefined,
      text: p.text.slice(0, 30000),
      photos: Array.isArray(p.photos) ? p.photos.filter((x): x is string => typeof x === "string").slice(0, 60) : [],
    };
  } catch {
    return null;
  }
}
