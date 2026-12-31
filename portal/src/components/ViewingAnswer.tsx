import type { Booking } from "@/lib/api";
import { Status } from "./Status";
import { t } from "@/lib/i18n";

/** What the customer said to the reminder: «جاي» or another time. Nothing before they answer, or once it is over. */
export function ViewingAnswer({ b }: { b: Booking }) {
  if (b.status !== "CONFIRMED") return null;
  return b.changeAskedAt ? <Status tone="warn">{t("يبي وقت ثاني")}</Status> : b.comingAt ? <Status tone="ok">{t("قال إنه جاي")}</Status> : null;
}
