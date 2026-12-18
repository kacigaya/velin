import type { Metadata, Viewport } from "next";
import localFont from "next/font/local";
import { site } from "./config";
import "./tokens.css";
import "./globals.css";

const sans = localFont({
  src: "./fonts/google-sans-flex.woff2",
  weight: "300 800",
  display: "swap",
  variable: "--font-sans",
});

const base = process.env.BASE_PATH;

export const metadata: Metadata = {
  // SITE_URL is the Pages URL from the workflow, so a custom domain works; locally it falls back.
  metadataBase: new URL(`${(process.env.SITE_URL || `https://${site.repo.split("/")[0].toLowerCase()}.github.io${base}`).replace(/\/$/, "")}/`),
  alternates: { canonical: "./" },
  title: site.title,
  description: site.description,
  icons: { icon: `${base}/logo.svg`, apple: `${base}/apple-touch-icon.png` },
  openGraph: {
    title: site.name,
    description: site.description,
    type: "website",
    url: "./",
    siteName: site.name,
    images: [{ url: "og.png", width: 1200, height: 630, alt: `${site.name}: ${site.headline.before}${site.headline.mark}${site.headline.after}` }],
  },
  twitter: { card: "summary_large_image" },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: site.themeColor.light },
    { media: "(prefers-color-scheme: dark)", color: site.themeColor.dark },
  ],
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" className={sans.variable} suppressHydrationWarning>
      <body>
        <script dangerouslySetInnerHTML={{ __html: `document.documentElement.classList.add("js")` }} />
        {children}
      </body>
    </html>
  );
}
