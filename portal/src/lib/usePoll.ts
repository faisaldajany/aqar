import { useEffect, useRef } from "react";

/** Loads again every so often while the page is looked at. A tab in the background asks for nothing, and catches up when it is opened. */
export function usePoll(load: () => unknown, ms: number) {
  const latest = useRef(load);
  useEffect(() => { latest.current = load; });
  useEffect(() => {
    const again = () => { if (!document.hidden) void latest.current(); };
    const timer = setInterval(again, ms);
    document.addEventListener("visibilitychange", again);
    return () => { clearInterval(timer); document.removeEventListener("visibilitychange", again); };
  }, [ms]);
}
