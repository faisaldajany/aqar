"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Status, type Tone } from "@/components/Status";
import { Table } from "@/components/Table";
import { Upgrade } from "@/components/Upgrade";
import { api, timeAgoAr, type MaintenanceReport } from "@/lib/api";
import { useAct } from "@/lib/useAct";
import { useHas } from "../session";
import { t } from "@/lib/i18n";
import { named } from "@/lib/names";

const STATUS: Record<MaintenanceReport["status"], [string, Tone]> = { OPEN: [t("جديد"), "warn"], WORKING: [t("نشتغل عليه"), "plain"], DONE: [t("خلص"), "ok"] };

/** What tenants reported on WhatsApp, until it is fixed. */
export function Maintenance() {
  const has = useHas("MAINTENANCE"), { busy, note, error, act } = useAct();
  const [list, setList] = useState<MaintenanceReport[] | null>(null);
  useEffect(() => { api<MaintenanceReport[]>("/maintenance").then(setList).catch(() => undefined); }, []);
  if (!has) return <Upgrade feature="MAINTENANCE" />;
  if (!list) return null;
  const run = (path: string, json: unknown, told: string, not: string) => act(async () => {
    const x = await api<{ told: boolean; reports: MaintenanceReport[] }>(`/maintenance/${path}`, { method: "POST", json });
    setList(x.reports);
    return x.told ? told : not;
  });
  const move = (m: MaintenanceReport, status: MaintenanceReport["status"]) => run(`${m.id}/status`, { status }, t("وصل المستأجر التحديث"), t("انحفظ، وما وصل المستأجر. بلغه بنفسك"));
  return (
    <>
      {error && <p className="err" role="alert">{error}</p>}
      {note && <p className="small" role="status">{note}</p>}
      {list.length === 0 ? <section className="card emptystate"><h2>{t("ما فيه بلاغات")}</h2></section> : (
        <Table head={[t("البلاغ"), t("الحالة"), t("المالك"), ""]}>
          {list.map((m) => (
            <tr key={m.id}>
              <td><b style={{ whiteSpace: "pre-line" }}>{m.details}</b><div className="small muted"><Link href={`/inbox?c=${m.conversationId}`}>{m.tenant}</Link>{t` في ${named(m.title)}، ${timeAgoAr(m.at)}`}</div></td>
              <td><Status tone={STATUS[m.status][1]}>{STATUS[m.status][0]}</Status>{m.urgent && m.status !== "DONE" && <div><Status tone="bad">{t("مستعجل")}</Status></div>}</td>
              <td>{m.ownerTold ? t("عنده خبر") : !m.hasOwner ? <span className="muted">{t("بدون جوال")}</span> : <button type="button" className="linkbtn" disabled={busy} onClick={() => void run(`${m.id}/owner`, {}, t("وصل المالك"), "")}>{t("بلغه")}</button>}</td>
              <td>{m.status !== "DONE" && <div className="rowbtns">
                {m.status === "OPEN" && <button type="button" className="btn primary" disabled={busy} onClick={() => void move(m, "WORKING")}>{t("بدأنا فيه")}</button>}
                <button type="button" className={m.status === "OPEN" ? "btn" : "btn primary"} disabled={busy} onClick={() => void move(m, "DONE")}>{t("خلص")}</button>
              </div>}</td>
            </tr>
          ))}
        </Table>
      )}
    </>
  );
}
