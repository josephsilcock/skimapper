import { request } from "./request.ts";
import { quote, SiteError } from "./site.ts";

const TAG = "resort-packages";
/** GitHub's limit for one release. */
export const ARCHIVE_LIMIT = 1_000;

const DESCRIPTION = `Every version of every resort that SkiMapper has published. The \
[publish workflow](../../actions/workflows/publish.yml) adds them, and needs all of them to publish again, so don't \
change or delete any.

Runs and lifts: OpenSkiData, from OpenSkiMap.org. Data © OpenStreetMap contributors, under the ODbL, Skimap.org, \
Who's On First and © Mapterhorn. Base map: Protomaps.

The resort files are published under the \
[Open Database License (ODbL) 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Each archive has the licences of \
its font and icons.`;

export interface Archive {
  name: string;
  url: string;
}

interface Asset extends Archive {
  id: number;
  state: string;
}

export interface Repository {
  /** The address of GitHub's API. */
  api: string;
  /** Such as `owner/name`. */
  name: string;
  token: string;
}

/** The GitHub release that keeps every published version. Nothing here replaces or deletes a complete archive. */
export class Release {
  private readonly repository: Repository;
  private readonly assets: Asset[];
  /** Null until the first publish makes it. */
  private release: { id: number; upload_url: string } | null;

  private constructor(repository: Repository, release: { id: number; upload_url: string } | null, assets: Asset[]) {
    this.repository = repository;
    this.release = release;
    this.assets = assets;
  }

  static async read(repository: Repository): Promise<Release> {
    const address = `${repository.api}/repos/${repository.name}/releases`;
    const release = await call(repository, `${address}/tags/${TAG}`, {}, 404);
    const assets: Asset[] = [];
    for (let page = 1; release !== null; page++) {
      const found = await call(repository, `${address}/${release.id}/assets?per_page=100&page=${page}`);
      assets.push(...found);
      if (found.length < 100) break;
    }
    return new Release(repository, release, assets);
  }

  /** The complete archives. An upload that failed can leave a part of one, which was never published. */
  get archives(): Archive[] {
    return this.assets.filter((asset) => asset.state === "uploaded");
  }

  async download({ name, url }: Archive): Promise<Buffer> {
    const { status, body } = await send(this.repository, name, url, { headers: { Accept: "application/octet-stream" } });
    if (status !== 200) throw new SiteError([`${name} can't be downloaded from the release: status ${status}`]);
    return body;
  }

  async add(name: string, bytes: Buffer): Promise<void> {
    const releases = `${this.repository.api}/repos/${this.repository.name}/releases`;
    this.release ??= await call(this.repository, releases, {
      method: "POST",
      body: JSON.stringify({ tag_name: TAG, name: "Resort packages", body: DESCRIPTION, make_latest: "false" }),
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
  }
}

function send(repository: Repository, what: string, address: string, options: RequestInit): Promise<{ status: number; body: Buffer }> {
  const headers = {
    Accept: "application/vnd.github+json",
    Authorization: `Bearer ${repository.token}`,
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
