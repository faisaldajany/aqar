import { fmt, type Listing } from "@/lib/api";
import { LogoMark } from "./Logo";

/** The A4 sign that hangs on the property. Only the printer shows it (globals.css, "The sign"). */
export function SignPaper({ l, qr, office, fal, phone }: { l: Listing; qr: string; office: string; fal: string; phone?: string | null }) {
  return (
    <div className="signpaper" aria-hidden="true">
      {/* Here and not in globals.css, where the receipts' page rule would win. No margins, so the browser's date and address are off the paper too. */}
      <style>{"@page { size: A4; margin: 0; }"}</style>
      <header>
        <b>{l.purpose === "SALE" ? "للبيع" : "للإيجار"}</b>
        <p>{l.propertyType}{l.areaSqm ? `، ${fmt(l.areaSqm)} م²` : ""}{l.rooms ? `، ${l.rooms} غرف` : ""}</p>
      </header>
      {/* eslint-disable-next-line @next/next/no-img-element */}
      {qr && <img src={qr} alt="" />}
      <p className="ask">صور الرمز، وشوف الصور والسعر</p>
      {phone && <bdi className="phone">{phone}</bdi>}
      <footer>
        <div><strong>{office}</strong><span>{`رخصة فال ${fal}`}</span><span>{`ترخيص الإعلان ${l.adLicense}`}</span></div>
        <div className="by"><span><LogoMark size={22} /><strong>حداء</strong></span><bdi>hidaaco.com</bdi></div>
      </footer>
    </div>
  );
}
