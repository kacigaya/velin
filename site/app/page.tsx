import type { ReactNode } from "react";
import { site, type Part } from "./config";
import { Demo } from "./demo";
import { DownloadCard } from "./download";
import { Reveal } from "./reveal";
import { latestDownloads } from "./release";

const base = process.env.BASE_PATH;
const repoUrl = `https://github.com/${site.repo}`;

function resolve(href: string) {
  if (href.startsWith("file:")) return `${repoUrl}/blob/HEAD/${href.slice(5)}`;
  if (href.startsWith("repo:")) return href.length > 5 ? `${repoUrl}/${href.slice(5)}` : repoUrl;
  return href;
}

function Text({ parts }: { parts: Part[] }) {
  return parts.map((p, i) =>
    typeof p === "string" ? (
      p
    ) : (
      <a key={i} href={resolve(p.href)}>
        {p.text}
      </a>
    ),
  );
}

const iconProps = {
  viewBox: "0 0 24 24",
  fill: "none",
  stroke: "currentColor",
  strokeWidth: 2,
  strokeLinecap: "round",
  strokeLinejoin: "round",
} as const;

const ICONS: Record<string, ReactNode> = {
  lock: (
    <svg {...iconProps} aria-hidden="true" focusable="false">
      <rect x="5" y="11" width="14" height="9" rx="2.5" />
      <path d="M8 11V8a4 4 0 0 1 8 0v3" />
      <path d="M12 14.5v2" />
    </svg>
  ),
  shield: (
    <svg {...iconProps} aria-hidden="true" focusable="false">
      <path d="M12 3.5 19 6v5c0 4.5-3 7.6-7 9-4-1.4-7-4.5-7-9V6Z" />
      <path d="m9.5 11.5 2 2 3.5-3.5" />
    </svg>
  ),
  sort: (
    <svg {...iconProps} aria-hidden="true" focusable="false">
      <path d="M7 4v13" />
      <path d="m4 14 3 3 3-3" />
      <path d="M17 20V7" />
      <path d="m14 10 3-3 3 3" />
    </svg>
  ),
  pen: (
    <svg {...iconProps} aria-hidden="true" focusable="false">
      <path d="m4 20 1-4L16.5 4.5a2.12 2.12 0 0 1 3 3L8 19Z" />
      <path d="m14.5 6.5 3 3" />
    </svg>
  ),
  offline: (
    <svg {...iconProps} aria-hidden="true" focusable="false">
      <rect x="7" y="3" width="10" height="18" rx="2.5" />
      <path d="M12 8v6" />
      <path d="m9.5 11.5 2.5 2.5 2.5-2.5" />
    </svg>
  ),
  devices: (
    <svg {...iconProps} aria-hidden="true" focusable="false">
      <rect x="2.5" y="5" width="13" height="9.5" rx="2" />
      <rect x="15" y="9.5" width="6.5" height="9.5" rx="1.8" />
      <path d="M6 18.5h6" />
    </svg>
  ),
};

export default async function Home() {
  const d = await latestDownloads(site.repo);
  return (
    <>
      <div className="amb-layer" aria-hidden="true">
        <div className="amb a" />
        <div className="amb b" />
        <div className="amb c" />
      </div>
      <Reveal />

      <header className="top">
        <div className="bar">
          <a className="brand" href={`${base}/`}>
            <img src={`${base}/logo.svg`} alt="" width={40} height={40} />
            {site.name}
          </a>
          <a className="nav-cta" href={repoUrl}>
            Source code
          </a>
        </div>
      </header>

      <main>
        <section className={site.demo ? "hero" : "hero hero-solo"} aria-labelledby="title">
          <div className="hero-text rv">
            <h1 id="title">{site.headline}</h1>
            <p className="lead">{site.lead}</p>

            <DownloadCard initial={d} />
          </div>

          {site.demo && (
            <Demo
              src={`${base}/${site.demo.video}`}
              poster={`${base}/${site.demo.poster}`}
              width={site.demo.width}
              height={site.demo.height}
              caption={site.demo.caption}
            />
          )}
        </section>

        <section className="features" aria-labelledby="features-title">
          <div className="head rv">
            <h2 id="features-title">{site.features.title}</h2>
          </div>
          <dl className="grid">
            {site.features.items.map((f) => (
              <div key={f.name} className={`card rv pop ${f.accent}`}>
                <span className="ico" aria-hidden="true">
                  {ICONS[f.icon]}
                </span>
                <dt>{f.name}</dt>
                <dd>{f.text}</dd>
              </div>
            ))}
          </dl>
          {site.features.aside && (
            <p className="aside rv">
              <Text parts={site.features.aside} />
            </p>
          )}
        </section>

        {site.privacy && (
          <section className="privacy" aria-labelledby="privacy-title">
            <div className="privacy-inner">
              <div className="head rv">
                <h2 id="privacy-title">{site.privacy.title}</h2>
              </div>
              <p className="rv">{site.privacy.intro}</p>
              <div className="table-wrap rv pop">
                <table>
                  <thead>
                    <tr>
                      <th scope="col">Service</th>
                      <th scope="col">Use</th>
                      <th scope="col">Data sent</th>
                    </tr>
                  </thead>
                  <tbody>
                    {site.privacy.services.map((s) => (
                      <tr key={s.name}>
                        <th scope="row">
                          <a href={s.href}>{s.name}</a>
                        </th>
                        <td data-label="Use">{s.use}</td>
                        <td data-label="Data sent">{s.sent}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <p className="rv">
                <Text parts={site.privacy.outro} />
              </p>
            </div>
          </section>
        )}

        <section className="install" aria-labelledby="install-title">
          <div className="head rv">
            <h2 id="install-title">Install</h2>
          </div>
          <ol className="steps">
            <li className="rv pop">
              <span>
                On your Android device, select <a href="#download">Download APK</a>.
              </span>
            </li>
            {site.install.map((step) => (
              <li key={step} className="rv pop">
                <span>{step}</span>
              </li>
            ))}
          </ol>
        </section>
      </main>

      <footer>
        <div className="cols">
          <div>
            <p>
              <Text parts={site.footer.license} />
            </p>
            {site.footer.credits.map((line, i) => (
              <p key={i} className="credits">
                <Text parts={line} />
              </p>
            ))}
          </div>
          <ul className="links">
            {site.footer.links.map((l) => (
              <li key={l.text}>
                <a href={resolve(l.href)}>{l.text}</a>
              </li>
            ))}
          </ul>
        </div>
      </footer>
    </>
  );
}
