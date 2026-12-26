import { gunzipSync, gzipSync } from "node:zlib";
import { quote, SiteError } from "./site.ts";

const BLOCK = 512;
/** Far more than any package, so that a damaged archive can't fill the memory. */
const LARGEST = 512 * 1024 * 1024;

/** Makes a `.tar.gz` that `tar -xzf` can open. The same files always give the same bytes. */
export function pack(files: Map<string, Uint8Array>): Buffer {
  const blocks: Uint8Array[] = [];
  for (const [path, bytes] of files) {
    if (Buffer.byteLength(path) > 100) throw new SiteError([`${quote(path)} is too long for an archive`]);
    const header = Buffer.alloc(BLOCK);
    header.write(path, 0);
    header.write("0000644\0", 100);
    header.write("0000000\0", 108);
    header.write("0000000\0", 116);
    header.write(`${bytes.length.toString(8).padStart(11, "0")}\0`, 124);
    header.write("00000000000\0", 136);
    header.write("0", 156);
    header.write("ustar\x0000", 257);
    header.write(`${checksum(header).toString(8).padStart(6, "0")}\0 `, 148);
    blocks.push(header, bytes, Buffer.alloc((BLOCK - (bytes.length % BLOCK)) % BLOCK));
  }
  blocks.push(Buffer.alloc(2 * BLOCK));
  return gzipSync(Buffer.concat(blocks));
}

/** Reads an archive that [pack] made. It has only files, so links, folders and everything else are refused. */
export function unpack(archive: Uint8Array): Map<string, Buffer> {
  let bytes: Buffer;
  try {
    bytes = gunzipSync(archive, { maxOutputLength: LARGEST });
  } catch {
    throw new SiteError(["it is damaged, or isn't a .tar.gz file"]);
  }
  const files = new Map<string, Buffer>();
  for (let position = 0; position + BLOCK <= bytes.length;) {
    const header = bytes.subarray(position, position + BLOCK);
    if (header.every((byte) => byte === 0)) return files;
    const text = (start: number, length: number) => header.toString("utf8", start, start + length).split("\0")[0]!;
    if (parseInt(text(148, 8), 8) !== checksum(header)) throw new SiteError(["it is damaged"]);
    const path = text(345, 155) === "" ? text(0, 100) : `${text(345, 155)}/${text(0, 100)}`;
    if (header[156] !== 0x30) throw new SiteError([`${quote(path)} isn't an ordinary file`]);
    if (files.has(path)) throw new SiteError([`${quote(path)} is in it twice`]);
    const size = parseInt(text(124, 12), 8);
    const start = position + BLOCK;
    if (!(size >= 0 && start + size <= bytes.length)) throw new SiteError(["it is cut short"]);
    files.set(path, bytes.subarray(start, start + size));
    position = start + Math.ceil(size / BLOCK) * BLOCK;
  }
  throw new SiteError(["it is cut short"]);
}

/** The sum of the header's bytes, with the eight that hold the checksum counted as spaces. */
function checksum(header: Buffer): number {
  return header.reduce((sum, byte, index) => sum + (index >= 148 && index < 156 ? 0x20 : byte), 0);
}
