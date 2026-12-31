"use client";

import { PageError } from "@/components/PageError";

/** Inside the portal the menu stays, so the other pages can still be opened. */
export default function AppError({ error }: { error: Error }) {
  return <PageError error={error} />;
}
