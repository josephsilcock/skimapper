import type { NamedItem, ResortItems } from "./id-list.ts";

export interface BuiltResort extends ResortItems {
  id: string;
  reason: string;
  /** The runs and lifts in the live version, or null if the resort isn't live. */
  live: NamedItem[] | null;
  report: string;
  /** The build failed its checks, so it has no runs or lifts here. */
  failed?: boolean;
}

/**
 * Returns the runs and lifts that a built resort has and the live version doesn't, and the other way round. A run that
 * becomes a freeride run, or stops being one, is in both.
 */
export function changesIn({ runs, lifts, freeride, live }: BuiltResort): { added: NamedItem[]; removed: NamedItem[] } {
  const now = [...runs, ...lifts, ...freeride];
  const key = ({ id, isFreeride }: NamedItem) => `${id} ${isFreeride ?? false}`;
  const without = (items: NamedItem[], others: NamedItem[]) => {
    const keys = new Set(others.map(key));
    return items.filter((item) => !keys.has(key(item)));
  };
  return { added: without(now, live ?? []), removed: without(live ?? [], now) };
}

export function describeChanges(built: BuiltResort): string {
  const { added, removed } = changesIn(built);
  const describe = ({ id, name, isFreeride }: NamedItem) =>
    `  ${id}, ${name?.replace(/\p{Cc}/gu, " ") ?? "no name"}${isFreeride ? " (freeride)" : ""}`;
  const part = (title: string, items: NamedItem[]) => [`${title}: ${items.length}`, ...items.map(describe)];
  return [...part("Added", added), ...part("Removed", removed)].join("\n") + "\n";
}

/**
 * Says in Markdown what was built, in at most [limit] bytes unless the counts alone are longer. What doesn't fit is only
 * named, with the lists of changes kept before the reports.
 */
export function describeBuilt(resorts: BuiltResort[], limit: number): string {
  if (resorts.length === 0) return "**Built:** none.";
  const parts = resorts.map((resort) => {
    if (resort.failed) {
      return { heading: `### ${resort.id}\n\n${resort.reason}. The build failed its checks.`, changes: "", report: fold("Full report", resort.report, false) };
    }
    const { added, removed } = changesIn(resort);
    const compared = resort.live === null
      ? "It isn't live, so all of them are added."
      : `Since the live version, ${added.length} added and ${removed.length} removed.`;
    return {
      heading: `### ${resort.id}\n\n${resort.reason}. It has ${resort.runs.length} runs, ${resort.freeride.length} freeride runs and ${resort.lifts.length} lifts. ${compared}`,
      changes: added.length + removed.length === 0 ? "" : fold("Added and removed", describeChanges(resort), true),
      report: fold("Full report", resort.report, false),
    };
  });

  const missing: string[] = [];
  // Room for the sentence that names what is missing.
  let left = limit - 300 - parts.reduce((sum, { heading }) => sum + Buffer.byteLength(heading) + 4, 0) - 60 * resorts.length;
  for (const [kind, title] of [["changes", "added and removed"], ["report", "report"]] as const) {
    for (const [index, part] of parts.entries()) {
      const size = Buffer.byteLength(part[kind]) + 4;
      if (size <= left) left -= size;
      else {
        part[kind] = "";
        missing.push(`${resorts[index]!.id} (${title})`);
      }
    }
  }
  return [
    `**Built:** ${resorts.filter(({ failed }) => !failed).length}.`,
    ...(missing.length === 0 ? [] : [
      `**Too long for this summary:** ${missing.join(", ")}. Read them in \`reports\` in this run's \`resort-data\` artifact.`,
    ]),
    ...parts.flatMap(({ heading, changes, report }) => [heading, changes, report].filter((text) => text !== "")),
  ].join("\n\n");
}

/** Text from OpenSkiData is escaped inside `<pre>`, where Markdown isn't read, so a name can't add links or formatting. */
function fold(title: string, text: string, isOpen: boolean): string {
  const escaped = text.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
  return `<details${isOpen ? " open" : ""}><summary>${title}</summary>\n\n<pre>\n${escaped}</pre>\n\n</details>`;
}
