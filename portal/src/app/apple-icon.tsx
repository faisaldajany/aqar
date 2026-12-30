import { ImageResponse } from "next/og";
import { dataUrl, mark } from "@/lib/mark";

export const size = { width: 180, height: 180 };
export const contentType = "image/png";

/** The icon on a phone's home screen. The phone rounds the corners itself. */
export default function AppleIcon() {
  // eslint-disable-next-line @next/next/no-img-element
  return new ImageResponse(<img src={dataUrl(mark(0))} width={180} height={180} alt="" />, size);
}
