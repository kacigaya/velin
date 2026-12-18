import { site, type Part } from "./config";
import { Demo } from "./demo";
import { DownloadButton, DownloadCard, DownloadIcon } from "./download";
import { GitHubMark, Symbol } from "./icons";
import { motionStyle } from "./motion";
import { latestDownloads } from "./release";
import { Reveal } from "./reveal";

const base = process.env.BASE_PATH;
const repoUrl = `https://github.com/${site.repo}`;
const ACCENTS = ["a1", "a2", "a3"];
const SQUIGGLE = "M0 6" + Array.from({ length: 25 }, (_, k) => `Q${k * 8 + 4} ${k % 2 ? 11 : 1} ${(k + 1) * 8} 6`).join("");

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

export default async function Home() {
  const d = await latestDownloads(site.repo, process.env.GITHUB_TOKEN);

  const app = {
    "@context": "https://schema.org",
    "@type": "MobileApplication",
    name: site.name,
    description: site.description,
    operatingSystem: site.minAndroid,
    softwareVersion: d.tag.replace(/^v/, ""),
    downloadUrl: d.universal.url,
    offers: { "@type": "Offer", price: "0", priceCurrency: "USD" },
  };

  return (
    <>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(app).replaceAll("<", "\\u003c") }} />
      <style>{motionStyle()}</style>
      <Reveal />

      <header className="top">
        <div className="bar">
          <a className="brand" href={`${base}/`}>
            <img src={`${base}/logo.svg`} alt="" width={40} height={40} />
            {site.name}
          </a>
          <a className="icon-button" href={repoUrl} aria-label="Source code on GitHub" title="Source code on GitHub">
            <GitHubMark />
          </a>
          <a className="button small" href="#download">
            <DownloadIcon />
            <span className="label">Download</span>
          </a>
        </div>
      </header>

      <main>
        <section className="hero" aria-labelledby="title">
          <div className={site.screen ? "panel" : "panel solo"}>
            <div className="hero-text rv">
              <h1 id="title">
                {site.headline.before}
                <span className="mark">
                  {site.headline.mark}
                  <svg className="squiggle" viewBox="0 0 200 12" preserveAspectRatio="none" aria-hidden="true" focusable="false">
                    <path d={SQUIGGLE} />
                  </svg>
                </span>
                {site.headline.after}
              </h1>
              <p className="lead">{site.lead}</p>
              <DownloadCard initial={d} />
            </div>

            {site.screen && (
              <div className="phone">
                <img
                  src={`${base}/${site.screen.src}`}
                  alt={site.screen.alt}
                  width={site.screen.width}
                  height={site.screen.height}
                />
              </div>
            )}
          </div>
        </section>

        {site.demo && (
          <section className="demo" aria-labelledby="demo-title">
            <div className="panel dark rv">
              <div>
                <h2 id="demo-title">{site.demo.title}</h2>
                <p>{site.demo.caption}</p>
              </div>
              <Demo
                src={`${base}/${site.demo.video}`}
                poster={`${base}/${site.demo.poster}`}
                width={site.demo.width}
                height={site.demo.height}
                label={site.demo.caption}
              />
            </div>
          </section>
        )}

        <section className="features" aria-labelledby="features-title">
          <h2 id="features-title" className="rv">
            {site.features.title}
          </h2>
          <dl className="grid">
            {site.features.items.map((f, i) => (
              <div key={f.name} className={`card rv ${ACCENTS[i % 3]}`}>
                <dt>
                  <span className="ico" aria-hidden="true">
                    <Symbol d={f.icon} />
                  </span>
                  {f.name}
                </dt>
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
            <div className="panel tonal">
              <h2 id="privacy-title" className="rv">
                {site.privacy.title}
              </h2>
              <p className="rv">{site.privacy.intro}</p>
              <div className="table-wrap rv">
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
          <h2 id="install-title" className="rv">
            Install
          </h2>
          <ol className="steps">
            <li className="rv">
              <span>
                On your Android device, select <a href="#download">Download APK</a>.
              </span>
            </li>
            {site.install.map((step) => (
              <li key={step} className="rv">
                <span>{step}</span>
              </li>
            ))}
          </ol>
          <div className="panel dark closing rv">
            <h2>{site.closing}</h2>
            <div className="row">
              <DownloadButton initial={d} />
              <a className="button outline" href={repoUrl}>
                <GitHubMark />
                Source code
              </a>
            </div>
          </div>
        </section>
      </main>

      <footer>
        <div className="cols">
          <div>
            <p>
              <Text parts={site.footer.license} />
            </p>
            <p className="credits">
              {site.footer.credits.map((line, i) => (
                <span key={i}>
                  {i > 0 && " "}
                  <Text parts={line} />
                </span>
              ))}
            </p>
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
