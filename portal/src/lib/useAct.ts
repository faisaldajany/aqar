import { useState } from "react";
import { ApiError } from "./api";
import { t } from "@/lib/i18n";

/** One action at a time, with what to say after it: {@code note} when it worked, {@code error} when it did not. */
export function useAct() {
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState("");
  const [error, setError] = useState("");
  async function act(what: () => Promise<string | void>): Promise<boolean> {
    setBusy(true);
    setNote("");
    setError("");
    try {
      setNote((await what()) ?? "");
      return true;
    } catch (e) {
      setError(e instanceof ApiError ? e.message : t("تعذر الحفظ"));
      return false;
    } finally {
      setBusy(false);
    }
  }
  return { busy, note, error, act };
}
