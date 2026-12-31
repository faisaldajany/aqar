"use client";

import { PageError } from "@/components/PageError";

export default function SiteError({ error }: { error: Error }) {
  return <main className="auth"><PageError error={error} /></main>;
}
