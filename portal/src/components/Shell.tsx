"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { ReactNode, useEffect, useRef } from "react";
import { Icon } from "./Icon";
import { Logo, LogoMark } from "./Logo";
import { SiteFooter } from "./SiteFooter";
import { t, browserLang } from "@/lib/i18n";

export type ShellLink = { href: string; label: string; icon: string; current?: boolean };

/**
 * The portal's frame: a dark ground, a slim menu of icons that opens when it is pointed at or tabbed into, and the page
 * on one wide sheet. On a phone the menu is a drawer under a slim bar.
 */
export function Shell({ home, name, status, navLabel, groups, foot, notice, children }: {
  home: string;
  /** Whose portal this is, under the logo. */
  name: string;
  status: { text: string; ok: boolean };
  navLabel: string;
  groups: ShellLink[][];
  /** Rows at the foot of the menu; give each the class "railrow". */
  foot: ReactNode;
  /** Shown above every page, e.g. the demo's guide. */
  notice?: ReactNode;
  children: ReactNode;
}) {
  const path = usePathname();
  const sheet = useRef<HTMLDivElement>(null);
  const drawer = useRef<HTMLDialogElement>(null);

  // A new page starts at its top, and the menu lets go of the link that was chosen.
  useEffect(() => {
    if (sheet.current) sheet.current.scrollTop = 0;
    drawer.current?.close();
    const at = document.activeElement;
    if (at instanceof HTMLElement && at.closest(".rail")) at.blur();
  }, [path]);

  const menu = (
    <>
      <Link href={home} className="railrow railbrand" aria-label={name}>
        <span className="railicon"><LogoMark size={28} inverted /></span>
        <span className="railname"><b>{name}</b><small className={status.ok ? "on" : undefined}>{status.text}</small></span>
      </Link>
      <nav aria-label={navLabel}>
        {groups.map((links, i) => (
          <div key={i} className="railgroup">
            {links.map((n) => (
              <Link key={n.href} href={n.href} className="railrow" aria-current={n.current ? "page" : undefined}>
                <span className="railicon"><Icon name={n.icon} size={20} /></span>{n.label}
              </Link>
            ))}
          </div>
        ))}
      </nav>
      <div className="railgroup railfoot">{foot}</div>
    </>
  );

  return (
    <div className="shell">
      <aside className="rail"><div className="railin">{menu}</div></aside>
      <header className="topbar">
        <button type="button" onClick={() => drawer.current?.showModal()} aria-label={t("القائمة")}><Icon name="menu" size={22} /></button>
        <Link href={home} aria-label={t("الرئيسية")}><Logo size={22} inverted /></Link>
        <span>{name}</span>
      </header>
      <dialog ref={drawer} className="drawer" aria-label={navLabel} onClick={(e) => { if (e.target === e.currentTarget) e.currentTarget.close(); }}>
        <div className="railin">
          <button type="button" className="drawerclose" onClick={() => drawer.current?.close()} aria-label={t("إغلاق القائمة")}><Icon name="close" size={20} /></button>
          {menu}
        </div>
      </dialog>
      <div className="sheet" ref={sheet}>
        <main className="view">{notice}{children}</main>
        <SiteFooter lang={browserLang()} other="here" />
      </div>
    </div>
  );
}
