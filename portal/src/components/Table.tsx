"use client";

import { Children, cloneElement, isValidElement, useState, type CSSProperties, type ReactElement, type ReactNode } from "react";
import { FACTS, type Density } from "@/lib/density";
import { useFew } from "./Few";
import { t } from "@/lib/i18n";

type RowProps = { children?: ReactNode; "data-open"?: boolean };

/** A row that can hold back the facts that do not fit on a card. The style sheet hides them; a wide table shows them all. */
function row(tr: ReactElement<RowProps>, open: boolean, toggle: () => void): ReactElement {
  const cells = Children.toArray(tr.props.children);
  if (cells.length <= FACTS + 2) return tr; // the name, the facts and the actions
  return cloneElement(tr, { "data-open": open }, ...cells,
    <td key="more" className="morecell"><button type="button" className="linkbtn" aria-expanded={open} onClick={toggle}>{open ? t("أقل") : t("كل التفاصيل")}</button></td>);
}

/**
 * A table that becomes cards when there is no room for its columns, each value beside its column's name. The children are
 * the rows ({@code <tr>}). A column named "" (the actions) has no name on the card and takes its whole width. Long tables
 * start short, and so do the rows once they are cards (lib/density.ts).
 */
export function Table({ head, kind = "list", children }: { head: (string | false)[]; kind?: Density; children: ReactNode }) {
  const [open, setOpen] = useState<ReadonlySet<string>>(new Set());
  const { shown, more } = useFew(children, kind);
  const names = head.filter((h): h is string => h !== false);
  // The style sheet cannot read the headings, so it gets them as --c1, --c2… (globals.css, "Tables").
  const labels = Object.fromEntries(names.map((h, i) => [`--c${i + 1}`, JSON.stringify(h)])) as CSSProperties;
  const toggle = (key: string) => setOpen((was) => {
    const now = new Set(was);
    if (!now.delete(key)) now.add(key);
    return now;
  });
  return (
    <>
      <div className={`tbl fit ${names.length > 4 ? "wide" : "slim"}`} style={labels}>
        <table>
          {names.some(Boolean) && <thead><tr>{names.map((h, i) => <th key={i}>{h}</th>)}</tr></thead>}
          <tbody>
            {shown.map((r) => isValidElement<RowProps>(r) && r.type === "tr" ? row(r, open.has(String(r.key)), () => toggle(String(r.key))) : r)}
          </tbody>
        </table>
      </div>
      {more}
    </>
  );
}
