import type { Metadata } from "next";
import { CompanyLine } from "@/components/CompanyLine";
import { HomeInteractions } from "../HomeInteractions";
import { HOME_HTML_EN } from "../home-html-en";
import { HOME_STYLE } from "../home-style";

export const metadata: Metadata = {
  title: "Hidaa — an AI agent for real-estate offices",
  description: "More opportunities for your office, less work for you. Hidaa answers your office's WhatsApp 24 hours a day, books viewings, and shows you who asked earlier for a property like the one you just added.",
  alternates: { languages: { ar: "/" } },
};

/** The home page in English (the same design, left to right). The office app itself is in Arabic. */
export default function HomeEn() {
  return (
    <>
      <style>{HOME_STYLE}</style>
      <div id="home" lang="en" dir="ltr" dangerouslySetInnerHTML={{ __html: HOME_HTML_EN }} />
      <div className="company-bar" dir="ltr"><CompanyLine lang="en" /></div>
      <HomeInteractions lang="en" />
    </>
  );
}
