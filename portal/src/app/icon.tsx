import { mark } from "@/lib/mark";

export const contentType = "image/svg+xml";

/** The browser tab's icon. */
export default function Icon() {
  return new Response(mark(14), { headers: { "content-type": contentType } });
}
