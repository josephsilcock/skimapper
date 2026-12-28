import assert from "node:assert/strict";
import { copyFileSync, cpSync, existsSync, readFileSync, rmSync } from "node:fs";
import { dirname, join } from "node:path";
import type { Build } from "../publish/data-archives.ts";
import type { Outcome } from "../publish/outcomes.ts";
import { deleteOld, finish, keep, Publish, restore, whichListIsLive } from "../publish/publish.ts";
import { DATA, PACKAGES, Release, type Repository } from "../publish/release.ts";
import { listen, madeUp, PretendSite, Workspace, write } from "./support.ts";

let lastId = 99;

class PretendRelease {
  release: any = null;
  assets: { id: number; name: string; state: string; bytes: Buffer; created: string }[] = [];

  keep(name: string, bytes: Buffer, state = "uploaded"): void {
    const id = ++lastId;
    this.assets.push({ id, name, state, bytes, created: new Date(Date.UTC(2026, 11, 26, 0, 0, id)).toISOString() });
  }
}

/** Stands in for the part of GitHub's API that keeps the releases. */
export class PretendGitHub {
  readonly packages = new PretendRelease();
  readonly data = new PretendRelease();
  changes: string[] = [];
  repository!: Repository;
  /** Called before each change, with its route. It can throw to make GitHub fail. */
  onChange: (route: string) => void = () => {};
  /** Changes what is kept of an upload. */
  damage: (bytes: Buffer) => Buffer = (bytes) => bytes;

  async start(): Promise<this> {
    const kinds = { packages: this.packages, data: this.data };
    const api = await listen(async (request, response) => {
      const chunks: Buffer[] = [];
      for await (const chunk of request) chunks.push(chunk);
      const body = Buffer.concat(chunks);
      const url = new URL(request.url!, "http://github");
      const route = `${request.method} ${url.pathname.replace("/repos/owner/name/releases", "")}`;
      const answer = (status: number, json?: unknown) => response.writeHead(status).end(json === undefined ? "" : JSON.stringify(json));
      const describe = ({ id, name, state, bytes, created }: PretendRelease["assets"][number]) => ({
        id, name, state, size: bytes.length, created_at: created,
        url: `${api}/repos/owner/name/releases/assets/${id}`, browser_download_url: `${api}/download/${id}`,
      });
      const { authorization } = request.headers;
      if (authorization !== undefined && authorization !== "Bearer pretend") return answer(401, { message: "Bad credentials" });
      if (request.method !== "GET") {
        if (authorization === undefined) return answer(401, { message: "Requires authentication" });
        try {
          this.onChange(route);
        } catch {
          return answer(500, { message: "Pretend fault" });
        }
        this.changes.push(`${route}${url.search}`);
      }

      if (route === "POST ") {
        const wanted = JSON.parse(body.toString());
        const kind = wanted.tag_name === PACKAGES.tag ? "packages" : "data";
        kinds[kind].release = { ...wanted, id: kind, upload_url: `${api}/${kind}/upload{?name,label}` };
        return answer(201, kinds[kind].release);
      }
      for (const [kind, kept] of Object.entries(kinds)) {
        if (route === `GET /tags/${kind === "packages" ? PACKAGES.tag : DATA.tag}`) {
          return kept.release === null ? answer(404, { message: "Not Found" }) : answer(200, kept.release);
        }
        if (kept.release !== null && route === `GET /${kept.release.id}/assets`) {
          const page = Number(url.searchParams.get("page"));
          // GitHub doesn't promise an order, so this isn't by date.
          return answer(200, kept.assets.toReversed().slice((page - 1) * 100, page * 100).map(describe));
        }
        const asset = kept.assets.find(({ id }) => route.endsWith(`/${id}`));
        if (/^GET \/(assets|download)\//.test(route) && asset !== undefined) return response.writeHead(200).end(asset.bytes);
        if (route.startsWith("DELETE /assets/") && asset !== undefined) {
          kept.assets.splice(kept.assets.indexOf(asset), 1);
          return answer(204);
        }
        if (route === `POST /${kind}/upload`) {
          const name = url.searchParams.get("name")!;
          if (kept.assets.some((other) => other.name === name)) return answer(422, { message: "already_exists" });
          kept.keep(name, this.damage(body));
          return answer(201, { ...describe(kept.assets.at(-1)!), size: body.length });
        }
      }
      return answer(500, { message: `Unexpected: ${route}` });
    });
    this.repository = { api, name: "owner/name", token: "pretend" };
    return this;
  }
}

/** Resorts, their packages, and pretend versions of everywhere that the workflow publishes to. */
export class Publishing {
  readonly workspace = new Workspace();
  readonly online = new PretendSite();
  readonly github = new PretendGitHub();
  readonly baseMaps = join(this.workspace.parent, "base-maps");
  output: string[] = [];
  /** The resorts that the last run had to build. */
  builds: Build[] = [];
  runs = 0;
  /** What the resort job says about the resorts where something went wrong or looks wrong. */
  outcomes: Record<string, Partial<Outcome>> = {};
  packageFailures: Record<string, string> = {};
  /** What the last delete step printed. */
  deleted: string[] = [];

  static async start(...ids: string[]): Promise<Publishing> {
    const publishing = new Publishing();
    for (const id of ids) publishing.resort(id);
    await publishing.online.start();
    await publishing.github.start();
    return publishing;
  }

  resort(id: string, name?: string, baseMap?: string): void {
    this.workspace.resort(id, name, baseMap);
  }

  /** What would be in a clean checkout: only the settings. */
  checkout(): void {
    for (const id of ["one", "two"]) {
      for (const file of ["resort.json", "ids.json", "report.txt"]) rmSync(this.file(id, file), { force: true });
    }
  }

  settings(id: string, text: string): void {
    write(this.file(id, "settings.json"), text);
  }

  file(id: string, name: string): string {
    return join(this.workspace.folders.data, id, name);
  }

  read(id: string, name: string): string {
    return readFileSync(this.file(id, name), "utf8");
  }

  newFolder(): Publish {
    return new Publish(join(this.workspace.parent, `publish-${++this.runs}`));
  }

  releases(): Promise<[Release, Release]> {
    return Promise.all([Release.read(PACKAGES, this.github.repository), Release.read(DATA, this.github.repository)]);
  }

  /** Starts a run, without building anything. */
  async start({ firstPublish = false, recutAll = false, buildAll = false, resorts = "", automatic = false } = {}): Promise<Publish> {
    const publish = this.newFolder();
    const options = {
      data: this.workspace.folders.data, baseMaps: this.baseMaps, address: this.online.address, firstPublish, recutAll, buildAll,
      resorts, automatic,
    };
    this.builds = await restore(publish, ...await this.releases(), options, (line) => this.output.push(line));
    return publish;
  }

  /** Starts a run, and then puts back the files in the resorts' folders, as if the resort job had just built them. */
  async restore(options: Parameters<Publishing["start"]>[0] = {}): Promise<Publish> {
    const files = new Map(["one", "two"].flatMap((id) => ["resort.json", "ids.json", "report.txt"].map((name) => this.file(id, name)))
      .flatMap((file) => {
        try {
          return [[file, readFileSync(file, "utf8")] as const];
        } catch {
          return [];
        }
      }));
    const publish = await this.start(options);
    for (const [file, text] of files) write(file, text);
    return publish;
  }

  finish(publish: Publish, automatic = false) {
    const { data, packages } = this.workspace.folders;
    this.writeOutcomes(publish);
    return finish(publish, { data, packages, automatic }, (line) => this.output.push(line));
  }

  /** Writes what the resort job says about each resort that had to be built. */
  writeOutcomes(publish: Publish): void {
    const builds = this.builds.map(({ id }) => {
      const report = existsSync(this.file(id, "report.txt")) ? this.read(id, "report.txt") : null;
      return [id, { failure: null, findings: [], report, ...this.outcomes[id] }];
    });
    const packages = this.builds.map(({ id }) => {
      const message = this.packageFailures[id];
      return [id, { failure: message === undefined ? null : { message }, findings: [], report: null }];
    });
    write(publish.buildOutcomes, JSON.stringify(Object.fromEntries(builds)));
    write(publish.packageOutcomes, JSON.stringify(Object.fromEntries(packages)));
  }

  /**
   * Does what the publish job does, on its own copy of what was prepared. It can be run again.
   * [beforeDeleting] is called with that copy once the new list is live.
   */
  async runPublishJob(publish: Publish, live: "old" | "new" = "old", beforeDeleting: (job: Publish) => void = () => {}): Promise<void> {
    const job = this.newFolder();
    cpSync(dirname(publish.site), dirname(job.site), { recursive: true });
    assert.equal(await whichListIsLive(job, this.online.address), live);
    await this.keep(job);
    if (live === "old") this.online.deploy(job.site);
    copyFileSync(job.newList, job.oldList);
    this.online.deploy(job.site);
    beforeDeleting(job);
    this.deleted = [];
    await deleteOld(job, ...await this.releases(), this.online.address, (line) => this.deleted.push(line));
  }

  async keep(publish: Publish): Promise<void> {
    await keep(publish, ...await this.releases(), () => {});
  }

  async publishFirst(): Promise<Publish> {
    const publish = await this.restore({ firstPublish: true });
    await this.finish(publish);
    await this.runPublishJob(publish);
    return publish;
  }

  /** Builds a resort from the later source, packages it and publishes it. [ids] is the list that the build makes. */
  async publishLater(id: string, ids = madeUp("later", "ids.json")): Promise<Publish> {
    const publish = await this.start({ buildAll: true });
    this.workspace.build(id, "later");
    write(this.file(id, "ids.json"), ids);
    this.workspace.package(id);
    await this.finish(publish);
    await this.runPublishJob(publish);
    return publish;
  }

  get liveList(): Buffer {
    return this.online.files.get("v1/resorts.json")!;
  }
}

const LATER_RESORT = JSON.parse(madeUp("later", "resort.json"));
export const NEW_IN_LATER = [...LATER_RESORT.runs, ...LATER_RESORT.freeride.runs].map(({ id }: any) => id)
  .filter((id: string) => !madeUp("earlier", "ids.json").includes(id)) as string[];
