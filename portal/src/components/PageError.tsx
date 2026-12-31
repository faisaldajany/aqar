"use client";

import { useEffect, useState } from "react";
import { ErrorNote } from "./Form";
import { useLang } from "./LangProvider";

/** A page left open over an update asks for files that are gone. Loading it again is the whole fix, so it is done once by itself. */
const outOfDate = (e: Error) => e.name === "ChunkLoadError" || /loading (css )?chunk|dynamically imported module/i.test(e.message);
const RELOADED = "hidaa:reloaded";

function reloadOnce(): boolean {
  try {
    if (Date.now() - Number(sessionStorage.getItem(RELOADED) ?? 0) < 60_000) return false;
    sessionStorage.setItem(RELOADED, String(Date.now()));
  } catch {
    return false; // no storage: better the message than reloading forever
  }
  location.reload();
  return true;
}

/** What went wrong, a way to tell the team, and the page again. */
export function Broken({ error }: { error: unknown }) {
  const { t } = useLang();
  return (
    <div className="card pageerror">
      <ErrorNote error={error} />
      <button type="button" className="btn primary" onClick={() => location.reload()}>{t("حدث الصفحة")}</button>
    </div>
  );
}

/** A page that broke while it was being drawn. */
export function PageError({ error }: { error: Error }) {
  const { t } = useLang();
  const [reloading, setReloading] = useState(outOfDate(error));
  useEffect(() => { if (outOfDate(error) && !reloadOnce()) setReloading(false); }, [error]);
  if (reloading) return <p className="muted">{t("جار التحميل…")}</p>;
  return <Broken error={error} />;
}
