import { request } from "./request.ts";
import { quote, SiteError } from "./site.ts";

/** GitHub's limit for one release. */
export const ARCHIVE_LIMIT = 1_000;

export interface ReleaseKind {
  tag: string;
  title: string;
  /** In Markdown. */
  description: string;
}

/** The latest two versions of every resort's package. */
export const PACKAGES: ReleaseKind = {
  tag: "resort-packages",
  title: "Resort packages",
  description: `The latest two versions of every resort that SkiMapper has published. The \
[publish workflow](../../actions/workflows/publish.yml) adds new versions and deletes old ones. It needs the rest to \
publish again, so nobody else should change or delete any.

Runs and lifts: OpenSkiData, from OpenSkiMap.org. Data © OpenStreetMap contributors, under the ODbL, Skimap.org, \
Who's On First and © Mapterhorn. Base map: Protomaps.

The resort files are published under the \
[Open Database License (ODbL) 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Each archive has the licences of \
its font and icons.`,
};

/** Every resort's list of IDs, in the data archives of its latest published versions. */
export const DATA: ReleaseKind = {
  tag: "resort-data",
  title: "Resort data",
  description: `Every run and lift ID that each resort in SkiMapper has had. The \
[publish workflow](../../actions/workflows/publish.yml) adds an archive for each version that it publishes, and \
deletes old ones once a newer one has all their IDs. It needs the rest, so nobody else should: **don't change or delete \
anything here**. If a list were lost, an old ID could be given to a different run.

Runs and lifts: OpenSkiData, from OpenSkiMap.org. Data © OpenStreetMap contributors, under the ODbL, Skimap.org, \
Who's On First and © Mapterhorn.

The lists are published under the [Open Database License (ODbL) 1.0](https://opendatacommons.org/licenses/odbl/1-0/).`,
};

export interface Archive {
  name: string;
  url: string;
}

interface Asset extends Archive {
  id: number;
  state: string;
  created_at: string;
  browser_download_url: string;
}

export interface Repository {
  /** The address of GitHub's API. */
  api: string;
  /** Such as `owner/name`. */
  name: string;
  /** Not needed to read a public repository. */
  token?: string;
}

/** A GitHub release that keeps archives. Nothing here replaces a complete one. */
export class Release {
  readonly kind: ReleaseKind;
  private readonly repository: Repository;
  private readonly assets: Asset[];
  /** Null until the first publish makes it. */
  private release: { id: number; upload_url: string } | null;

  private constructor(
    kind: ReleaseKind,
    repository: Repository,
    release: { id: number; upload_url: string } | null,
    assets: Asset[],
  ) {
    this.kind = kind;
    this.repository = repository;
    this.release = release;
    this.assets = assets;
  }

  static async read(kind: ReleaseKind, repository: Repository): Promise<Release> {
    const address = `${repository.api}/repos/${repository.name}/releases`;
    const release = await call(repository, `${address}/tags/${kind.tag}`, {}, 404);
    const assets: Asset[] = [];
    for (let page = 1; release !== null; page++) {
      const found = await call(repository, `${address}/${release.id}/assets?per_page=100&page=${page}`);
      assets.push(...found);
      if (found.length < 100) break;
    }
    return new Release(kind, repository, release, assets);
  }

  get exists(): boolean {
    return this.release !== null;
  }

  /** The complete archives, oldest first. An upload that failed can leave a part of one, which was never published. */
  get archives(): Archive[] {
    return this.assets.filter((asset) => asset.state === "uploaded")
      .sort((a, b) => a.created_at.localeCompare(b.created_at) || a.id - b.id)
      // Without a token, GitHub's API allows only 60 requests an hour, but its web addresses have no such limit.
      .map((asset) => ({ name: asset.name, url: this.repository.token === undefined ? asset.browser_download_url : asset.url }));
  }

  async download({ name, url }: Archive): Promise<Buffer> {
    const { status, body } = await send(this.repository, name, url, { headers: { Accept: "application/octet-stream" } });
    if (status !== 200) throw new SiteError([`${name} can't be downloaded from the release: status ${status}`]);
    return body;
  }

  /** Uploads an archive and returns it. */
  async add(name: string, bytes: Buffer): Promise<Archive> {
    const releases = `${this.repository.api}/repos/${this.repository.name}/releases`;
    this.release ??= await call(this.repository, releases, {
      method: "POST",
      body: JSON.stringify({
        tag_name: this.kind.tag,
        name: this.kind.title,
        body: this.kind.description,
        // GitHub can mark a full release as the latest by itself, even with make_latest "false", but never a pre-release.
        prerelease: true,
        make_latest: "false",
      }),
    });
    const partial = this.assets.find((asset) => asset.name === name && asset.state !== "uploaded");
    if (partial !== undefined) await call(this.repository, `${releases}/assets/${partial.id}`, { method: "DELETE" });
    const upload = this.release!.upload_url.replace(/\{.*$/, "");
    const asset = await call(this.repository, `${upload}?name=${encodeURIComponent(name)}`, {
      method: "POST",
      headers: { "Content-Type": "application/gzip" },
      body: new Uint8Array(bytes),
    });
    if (asset.state !== "uploaded" || asset.name !== name || asset.size !== bytes.length) {
      throw new SiteError([`${name} wasn't kept in full`]);
    }
    return { name, url: asset.url };
  }

  async delete(name: string): Promise<void> {
    const { id } = this.assets.find((asset) => asset.name === name && asset.state === "uploaded")!;
    await call(this.repository, `${this.repository.api}/repos/${this.repository.name}/releases/assets/${id}`, { method: "DELETE" });
  }
}

function send(repository: Repository, what: string, address: string, options: RequestInit): Promise<{ status: number; body: Buffer }> {
  const headers = {
    Accept: "application/vnd.github+json",
    ...(repository.token === undefined ? {} : { Authorization: `Bearer ${repository.token}` }),
    "X-GitHub-Api-Version": "2022-11-28",
    ...options.headers,
  };
  return request(what, address, { ...options, headers });
}

/** Returns GitHub's answer, or null if there is none or its status is [absent]. */
async function call(repository: Repository, address: string, options: RequestInit = {}, absent?: number): Promise<any> {
  const { status, body } = await send(repository, address, address, options);
  if (status === absent || status === 204) return null;
  if (status >= 200 && status < 300) return JSON.parse(body.toString());
  let message = "";
  try {
    message = `, ${quote(JSON.parse(body.toString()).message)}`;
  } catch {
    // Some faults aren't in JSON. The status says enough.
  }
  throw new SiteError([`GitHub refused ${options.method ?? "GET"} ${address}: status ${status}${message}`]);
}
