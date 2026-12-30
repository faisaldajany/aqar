import type { Booking } from "@/lib/api";
import { Status } from "./Status";

/** What the customer said to the reminder: «جاي» or another time. Nothing before they answer, or once it is over. */
export function ViewingAnswer({ b }: { b: Booking }) {
  if (b.status !== "CONFIRMED") return null;
  return b.changeAskedAt ? <Status tone="warn">يبي وقت ثاني</Status> : b.comingAt ? <Status tone="ok">قال إنه جاي</Status> : null;
}
