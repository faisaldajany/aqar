/**
 * «أرسل إلى حداء»: a bookmark the office clicks while its ad is open on Aqar in its own browser. Aqar's Cloudflare
 * refuses Hidaa's server, but the office's browser already has the page, so the bookmark reads what is on screen:
 * the page text, the license data embedded in it, the address and the photo addresses. It then opens Hidaa's
 * /import-ad with all of that compressed in the address fragment (#…), which never leaves the browser, and the
 * listings page turns it into a draft the office reviews.
 */

export type AdPayload = { url?: string; text: string; photos: string[] };

export const PENDING_AD_KEY = "hidaa_ad_import";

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
  var photos = [];
  found.forEach(function (u) { if (u && /^https:\/\/([^/]+\.)?aqar\.fm\//.test(u) && photos.indexOf(u) < 0 && photos.length < 40) photos.push(u); });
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
