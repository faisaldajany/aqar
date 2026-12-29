import type { Metadata } from "next";
import { HomePage } from "../home/HomePage";

export const metadata: Metadata = {
  title: "Hidaa — an AI agent for real-estate offices",
  description: "Hidaa answers your real-estate office's WhatsApp 24 hours a day and books viewings, and when a property comes in that a customer asked for earlier, it shows you who, so you can send it in one tap",
  alternates: { languages: { ar: "/" } },
};

export default function HomeEn() {
  return <HomePage lang="en" />;
}
