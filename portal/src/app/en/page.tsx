import type { Metadata } from "next";
import { address } from "@/lib/seo";
import { HomePage } from "../home/HomePage";

export const metadata: Metadata = {
  title: "Hidaa | WhatsApp AI agent for real estate offices in Saudi Arabia",
  description: "Hidaa answers your real-estate office's WhatsApp 24 hours a day and books viewings, and when a property comes in that a customer asked for earlier, it shows you who, so you can send it in one tap",
  alternates: address("/en", "en"),
};

export default function HomeEn() {
  return <HomePage lang="en" />;
}
