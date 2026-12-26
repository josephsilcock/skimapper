import type { Finding } from "./outcomes.ts";
import { code, describePair } from "./uncertain-ids.ts";

const GUIDE = "https://github.com/josephsilcock/skimapper/blob/main/docs/development.md";

const HAND_RUN = "start a hand run with **Run workflow**";

/** What to do about each kind of reason, in Markdown. */
const NEXT = {
  build: (id: string) => `If the source is wrong, correct it in OpenStreetMap. If not, change \`resort-data/${id}/settings.json\`, merge that, then ${HAND_RUN}.`,
  ids: (id: string) => "Each new run or lift may be an old one redrawn. Compare the two places. Then add each entry to `sameAs` in " +
    `\`resort-data/${id}/settings.json\`, with \`true\` if they are the same or \`false\` if not, and why. Merge that, then ${HAND_RUN}.`,
  package: () => `Fix what it says, as in [If it fails](${GUIDE}#if-it-fails). Merge that, then ${HAND_RUN}.`,
  data: (id: string) => `If the changes are right, ${HAND_RUN} and \`${id}\` in \`resorts\`, read its summary and approve it. ` +
    "If they are wrong, correct them in OpenStreetMap or in the settings. Until then, do nothing.",
  new: () => `To add it, ${HAND_RUN}. A new resort also needs \`base_map_date\`.`,
  removed: () => `To stop offering it, ${HAND_RUN}. If that isn't what you want, put its folder back.`,
  settings: () => `Check the settings, then ${HAND_RUN}. If the area has changed, it also needs \`base_map_date\`.`,
  files: () => `Check the new style, fonts, icons or base map, then ${HAND_RUN}.`,
};

/** Why a resort is held back. [problem] and [items] are plain text, except that `ids` has pairs from the report. */
export interface Reason extends Finding {
  kind: keyof typeof NEXT;
}

export interface HeldBack {
  id: string;
  reasons: Reason[];
}

/** Explains the reasons in Markdown, with at most [most] items for each. */
function describeReasons({ id, reasons }: HeldBack, most: number, withNext: boolean): string {
  const lines = reasons.map(({ kind, problem, items }) => {
    const shown = items.slice(0, most).map((item) => (kind === "ids" ? describePair(item) : `- ${code(item)}`).replace(/^(?=.)/gm, "  "));
    const more = items.length > most ? [`  - and ${items.length - most} more. See \`reports/held-back.md\` in this run's \`resort-data\` artifact`] : [];
    return [`- **${problem}**`, ...shown, ...more].join("\n");
  });
  const next = [...new Set(reasons.map(({ kind }) => NEXT[kind](id)))];
  return [`### ${id}`, lines.join("\n"), ...(withNext ? ["**What to do:**", next.map((text) => `- ${text}`).join("\n")] : [])].join("\n\n");
}

/** Leaves out items until the text is at most [limit] bytes. Every resort and reason is always there. */
export function describeHeldBack(resorts: HeldBack[], limit: number, withNext = true): string {
  let text = "";
  for (const most of [Infinity, 1_000, 100, 10, 1, 0]) {
    text = resorts.map((resort) => describeReasons(resort, most, withNext)).join("\n\n");
    if (Buffer.byteLength(text) <= limit) break;
  }
  return text;
}
