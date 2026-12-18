export type Asset = { name: string; size: number; browser_download_url: string };
export type Release = {
  tag_name: string;
  html_url: string;
  published_at: string | null;
  draft: boolean;
  prerelease: boolean;
  assets: Asset[];
};

export type Apk = { abi: string; url: string; size: number };
export type Downloads = {
  tag: string;
  notesUrl: string;
  publishedAt: string | null;
  prerelease: boolean;
  universal: Apk;
  perAbi: Apk[];
};

const ABI = /[-_](universal|arm64-v8a|armeabi-v7a|x86_64|x86)(?:[-_][a-z]+)?\.apk$/;

export function pickDownloads(releases: Release[]): Downloads {
  const release = releases.find((r) => !r.draft);
  if (!release) throw new Error("No published release found");
  const apks = release.assets.filter((a) => a.name.endsWith(".apk"));
  const split = apks.flatMap((a): Apk[] => {
    const abi = ABI.exec(a.name)?.[1];
    return abi ? [{ abi, url: a.browser_download_url, size: a.size }] : [];
  });
  const universal =
    split.find((a) => a.abi === "universal") ??
    (apks.length === 1 && split.length === 0
      ? { abi: "universal", url: apks[0].browser_download_url, size: apks[0].size }
      : undefined);
  if (!universal) throw new Error(`${release.tag_name} has no universal APK`);
  return {
    tag: release.tag_name,
    notesUrl: release.html_url,
    publishedAt: release.published_at,
    prerelease: release.prerelease,
    universal,
    perAbi: split.filter((a) => a.abi !== "universal"),
  };
}

// The build retries a timeout, a network error, or a 5xx twice; the browser (no token) tries once.
export async function latestDownloads(repo: string, token?: string, wait = 2000): Promise<Downloads> {
  const headers: Record<string, string> = token ? { Authorization: `Bearer ${token}` } : {};
  const tries = token ? 3 : 1;
  for (let i = 1; ; i++) {
    let res: Response;
    try {
      res = await fetch(`https://api.github.com/repos/${repo}/releases?per_page=10`, {
        headers,
        signal: AbortSignal.timeout(8000),
      });
    } catch (e) {
      if (i >= tries) throw e;
      await new Promise((r) => setTimeout(r, wait * i));
      continue;
    }
    if (res.status >= 500 && i < tries) {
      await new Promise((r) => setTimeout(r, wait * i));
      continue;
    }
    if (!res.ok) throw new Error(`GitHub releases request failed: ${res.status}`);
    return pickDownloads((await res.json()) as Release[]);
  }
}
