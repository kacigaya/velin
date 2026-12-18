import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { ImageResponse } from "next/og";
import { site } from "../config";

// The iOS home screen icon: iOS ignores SVG icons, so the logo becomes a 180 px PNG at build time.
export const dynamic = "force-static";

export async function GET() {
  const logo = `data:image/svg+xml;base64,${(await readFile(join(process.cwd(), "public", "logo.svg"))).toString("base64")}`;
  return new ImageResponse(
    (
      <div style={{ display: "flex", width: "100%", height: "100%", background: site.themeColor.light }}>
        <img src={logo} width={180} height={180} />
      </div>
    ),
    { width: 180, height: 180 },
  );
}
