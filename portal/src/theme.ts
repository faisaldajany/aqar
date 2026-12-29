/**
 * Hidaa's colours. This is the only file to change: the home page, the portal, the icons, the link preview and the
 * share images all take theirs from here.
 *
 * To switch, write another name in USE. To try your own, change the colours of the one in use, or add a line.
 *
 *   dark    the dark ground, and (nearly) the colour of text
 *   accent  buttons and links. White text sits on it, so keep it deep
 *   bright  the logo's third dot on the dark ground, and links in dark mode, so keep it light
 *   paper   fields and the quiet background of alternate sections
 *   opening the home page's first screen: "dark" or "light"
 */
const USE: keyof typeof PALETTES = "steel";

const PALETTES = {
  steel:    { dark: "#182636", accent: "#4a7596", bright: "#8bb0cc", paper: "#f3f7fa", opening: "dark" },
  lafta:    { dark: "#101c33", accent: "#b8472f", bright: "#f08a6c", paper: "#e6eff7", opening: "light" },
  original: { dark: "#0f1420", accent: "#a3192d", bright: "#e0574f", paper: "#f6f5f2", opening: "dark" },
  light:    { dark: "#0f1420", accent: "#a3192d", bright: "#e0574f", paper: "#f6f5f2", opening: "light" },
  indigo:   { dark: "#0c1a33", accent: "#1d55b5", bright: "#6db3f2", paper: "#f3f6fa", opening: "dark" },
  palm:     { dark: "#0e251d", accent: "#1b7350", bright: "#e39a4f", paper: "#f3f6f2", opening: "dark" },
  clay:     { dark: "#2a1711", accent: "#a5432a", bright: "#e8a25c", paper: "#f7f2ee", opening: "dark" },
  lavender: { dark: "#1c1230", accent: "#6a3cb0", bright: "#c79bf2", paper: "#f6f4f9", opening: "dark" },
  sea:      { dark: "#08222a", accent: "#0c6c77", bright: "#f0a05a", paper: "#f2f6f6", opening: "dark" },
} as const;

export type Palette = { dark: string; accent: string; bright: string; paper: string; opening: "dark" | "light" };
export const COLOURS: Palette = PALETTES[USE];
