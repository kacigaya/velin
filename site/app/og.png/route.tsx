import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { ImageResponse } from "next/og";
import { site } from "../config";

// The social preview: the hero panel as a 1200x630 PNG, exported as out/og.png at build time.
// A route handler, not opengraph-image.tsx: that convention exports a file without an extension,
// which GitHub Pages serves as application/octet-stream.
export const dynamic = "force-static";
const size = { width: 1200, height: 630 };

const app = join(process.cwd(), "app");
const pub = join(process.cwd(), "public");

async function colors() {
  const css = await readFile(join(app, "tokens.css"), "utf8");
  const light = css.slice(0, css.indexOf("@media (prefers-color-scheme: dark)"));
  const role = (name: string) => {
    const m = light.match(new RegExp(`--md-sys-color-${name}:\\s*(#[0-9a-f]{6})`, "i"));
    if (!m) throw new Error(`tokens.css has no --md-sys-color-${name}`);
    return m[1];
  };
  return { bg: role("primary-container"), fg: role("on-primary-container"), pill: role("primary"), onPill: role("on-primary") };
}

const dataUri = async (file: string, type: string) => `data:${type};base64,${(await readFile(file)).toString("base64")}`;
const SQUIGGLE = "M0 6" + Array.from({ length: 25 }, (_, k) => `Q${k * 8 + 4} ${k % 2 ? 11 : 1} ${(k + 1) * 8} 6`).join("");

export async function GET() {
  const c = await colors();
  const logo = await dataUri(join(pub, "logo.svg"), "image/svg+xml");
  const screen = site.screen ? await dataUri(join(pub, site.screen.src), site.screen.src.endsWith(".png") ? "image/png" : "image/jpeg") : null;
  const words = (s: string) => s.split(" ").filter(Boolean);
  const before = words(site.headline.before);
  const after = words(site.headline.after);

  return new ImageResponse(
    (
      <div style={{ display: "flex", width: "100%", height: "100%", background: c.bg, color: c.fg, fontFamily: "Google Sans Flex", padding: "64px 72px", position: "relative" }}>
        <div style={{ display: "flex", flexDirection: "column", justifyContent: "space-between", width: screen ? 700 : 1056 }}>
          <div style={{ display: "flex", alignItems: "center", gap: 20 }}>
            <img src={logo} width={72} height={72} style={{ borderRadius: 18 }} />
            <span style={{ fontSize: 44, fontWeight: 800 }}>{site.name}</span>
          </div>
          <div style={{ display: "flex", flexWrap: "wrap", fontSize: 76, fontWeight: 800, lineHeight: 1.12, letterSpacing: "-0.035em", columnGap: 20 }}>
            {before.map((w, i) => <span key={`b${i}`}>{w}</span>)}
            <span style={{ display: "flex", position: "relative" }}>
              {site.headline.mark}
              <svg width="100%" height="14" viewBox="0 0 200 12" preserveAspectRatio="none" style={{ position: "absolute", left: 0, bottom: -6 }}>
                <path d={SQUIGGLE} fill="none" stroke={c.fg} strokeWidth="2" strokeLinecap="round" />
              </svg>
            </span>
            {after.map((w, i) => <span key={`a${i}`}>{w}</span>)}
          </div>
          <div style={{ display: "flex" }}>
            <span style={{ background: c.pill, color: c.onPill, fontSize: 28, fontWeight: 400, padding: "14px 28px", borderRadius: 32 }}>
              {`Download for ${site.minAndroid}`}
            </span>
          </div>
        </div>
        {screen && (
          <div style={{ display: "flex", position: "absolute", right: 96, top: 72, width: 320, height: 680, padding: 10, borderRadius: 48, background: "#1b1b1d" }}>
            <img src={screen} width={300} height={Math.round((300 * site.screen!.height) / site.screen!.width)} style={{ borderRadius: 38, objectFit: "cover", objectPosition: "top" }} />
          </div>
        )}
      </div>
    ),
    {
      ...size,
      fonts: [
        { name: "Google Sans Flex", data: await readFile(join(app, "fonts/google-sans-flex-400.ttf")), weight: 400, style: "normal" },
        { name: "Google Sans Flex", data: await readFile(join(app, "fonts/google-sans-flex-800.ttf")), weight: 800, style: "normal" },
      ],
    },
  );
}
