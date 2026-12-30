/** What a status asks of the reader: "warn" and "bad" are coloured because they need something done, the rest are plain. */
export type Tone = "ok" | "plain" | "idle" | "warn" | "bad";

/** A word or two of data about a row: text, never a shape, so it is not taken for a button. The one place statuses are styled. */
export function Status({ tone = "plain", children, ...rest }: { tone?: Tone } & React.HTMLAttributes<HTMLSpanElement>) {
  return <span {...rest} className={`status ${tone}`}>{children}</span>;
}
