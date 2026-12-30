/** Carries the ad a visitor came from to the next page or to WhatsApp, where their message names it. */
export const adQuery = (s: string | string[] | undefined) => (typeof s === "string" && /^[a-z0-9]{6}$/.test(s) ? `?s=${s}` : "");
