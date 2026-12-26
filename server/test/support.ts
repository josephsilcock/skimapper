import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { createServer, type RequestListener } from "node:http";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { after } from "node:test";
import { type Folders, prepareSite } from "../publish/prepare-site.ts";

export const repository = join(import.meta.dirname, "../..");
export const examples = join(repository, "formats/examples");

/** What the resort job makes from two versions of a made-up source. Its own tests check that it still does. */
export function madeUp(version: "earlier" | "later" | "undone", name: string): string {
  return readFileSync(join(repository, "resortJob/src/test/made-up-resort", version, name), "utf8");
}

export function sha256(bytes: Uint8Array | string): string {
  return createHash("sha256").update(bytes).digest("hex");
}

/** Temporary folders with made-up resorts, which are deleted when the test file ends. */
export class Workspace {
  readonly parent = mkdtempSync(join(tmpdir(), "skimapper-server-"));
  readonly folders: Folders = {
    data: join(this.parent, "resort-data"),
    packages: join(this.parent, "resort-data/.packages"),
    site: join(this.parent, "site"),
  };
  output: string[] = [];

  constructor() {
    after(() => rmSync(this.parent, { recursive: true, force: true }));
  }

  /** Makes a resort and its package, as the resort job would. */
  resort(id: string, name = "Test Mountain", baseMap = "A base map"): void {
    write(join(this.folders.data, id, "settings.json"), JSON.stringify({ id, name }));
    this.build(id, "earlier", name);
    this.package(id, baseMap);
  }

  /** Writes what the resort job makes from a version of the source. */
  build(id: string, version: "earlier" | "later", name = "Test Mountain"): void {
    write(join(this.folders.data, id, "resort.json"), JSON.stringify({ ...JSON.parse(madeUp(version, "resort.json")), name }));
    for (const file of ["ids.json", "report.txt"]) write(join(this.folders.data, id, file), madeUp(version, file));
  }

  package(id: string, baseMap = "A base map"): void {
    write(this.packaged(id, "resort.json"), readFileSync(join(this.folders.data, id, "resort.json"), "utf8"));
    write(this.packaged(id, "basemap.pmtiles"), baseMap);
    write(this.packaged(id, "style.json"), "{}");
    write(this.packaged(id, "sprites/sprite@2x.png"), "An icon");
    this.manifest(id);
  }

  packaged(id: string, path: string): string {
    return join(this.folders.packages, id, path);
  }

  /** Writes a manifest that is right for the files in the package. [change] can then make it wrong. */
  manifest(id: string, change: (manifest: any) => void = () => {}): void {
    rmSync(this.packaged(id, "manifest.json"), { force: true });
    const files = Object.fromEntries(
      [...contents(join(this.folders.packages, id))].map(([path, bytes]) => [path, sha256(bytes)]),
    );
    const manifest = {
      version: sha256(JSON.stringify(files)).slice(0, 16),
      files,
      baseMapArea: { west: 7.1, south: 46.0, east: 7.4, north: 46.2 },
    };
    change(manifest);
    write(this.packaged(id, "manifest.json"), JSON.stringify(manifest));
  }

  async prepare(): Promise<void> {
    this.output = [];
    await prepareSite(this.folders, (line) => this.output.push(line));
  }

  list(): any {
    return JSON.parse(readFileSync(join(this.folders.site, "v1/resorts.json"), "utf8"));
  }
}

export function write(file: string, text: string): void {
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, text);
}

export function filesIn(folder: string): string[] {
  return readdirSync(folder, { recursive: true, encoding: "utf8" })
    .filter((path) => statSync(join(folder, path)).isFile())
    .sort();
}

export function contents(folder: string): Map<string, Buffer> {
  return new Map(filesIn(folder).map((path) => [path, readFileSync(join(folder, path))]));
}

/** What would show that a file had been written again, even with the same contents. */
export function fileStates(folder: string): Map<string, string> {
  return new Map(
    filesIn(folder).map((path) => {
      const { ino, mtimeMs, size } = statSync(join(folder, path));
      return [path, `${ino} ${mtimeMs} ${size}`];
    }),
  );
}

/** Starts a server on this computer and returns its address. It stops when the test file ends. */
export async function listen(handler: RequestListener): Promise<string> {
  const server = createServer(handler);
  after(() => {
    server.close();
    server.closeAllConnections();
  });
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const address = server.address();
  assert.ok(typeof address === "object" && address !== null);
  return `http://127.0.0.1:${address.port}`;
}

/** Stands in for the published site. */
export class PretendSite {
  /** The files that are online, by their paths. */
  files = new Map<string, Buffer>();
  /** Changes an answer before it is sent. */
  change: (path: string, answer: PretendAnswer) => void = () => {};
  address = "";
  requests = 0;

  async start(): Promise<this> {
    this.address = await listen((request, response) => {
      this.requests++;
      const path = decodeURIComponent(request.url!).slice(1);
      const body = path === "_headers" ? undefined : this.files.get(path);
      const caching = path === "v1/resorts.json" ? "public, max-age=0, must-revalidate" : "public, max-age=31536000, immutable";
      const answer = body === undefined ? { status: 404, caching: "no-store", body: "" } : { status: 200, caching, body };
      this.change(path, answer);
      response.writeHead(answer.status, { "Cache-Control": answer.caching }).end(answer.body);
    });
    return this;
  }

  deploy(folder: string): void {
    this.files = contents(folder);
  }
}

export interface PretendAnswer {
  status: number;
  caching: string;
  body: string | Buffer;
}
