export const meta = {
  name: 'feature',
  description: 'Take one feature file through spec, build, six-lens review and merge',
  whenToUse: 'When the maintainer asks to build a specific feature. Pass its number, plus any answers to earlier questions.',
  phases: [
    { title: 'Spec', detail: 'write the spec or return questions' },
    { title: 'Build', detail: 'implement, then fix accepted findings' },
    { title: 'Review', detail: 'six lenses, then the lead reviewer decides' },
    { title: 'Merge', detail: 'merge the exact commit that was approved' },
  ],
}

const MAX_ROUNDS = 4

const LENSES = {
  correctness: 'Does it do what the spec says? Check every acceptance criterion, then look for logic, state, concurrency and failure-handling bugs.',
  testing: 'Would the tests catch a regression in each acceptance criterion? Look for missing cases, and for tests that cannot fail or only test mocks.',
  architecture: 'Does it fit the existing structure? Look at boundaries, coupling, duplication and needless abstraction.',
  documentation: 'What documentation does this make wrong or leave missing?',
  security: 'Look for injection, secrets, personal and location data exposure, unsafe dependencies and CI permissions. The repository is public.',
  nfrs: 'Look at performance, battery, offline behaviour, accessibility, analytics, observability and staying within free hosting tiers.',
}

const strings = { type: 'array', items: { type: 'string' } }
const object = (properties, required = Object.keys(properties)) => ({ type: 'object', properties, required })

const SPEC = object({
  status: { enum: ['ready', 'needs_input'] },
  spec: { type: 'string' },
  questions: strings,
  split: { type: 'array', items: { type: 'string' }, description: 'New feature files this one was split into, in build order, as "<number>: <title>"' },
})
const BUILD = object({
  status: { enum: ['done', 'blocked'] },
  pr: { type: 'integer', description: 'Pull request number, or 0 if there is none' },
  headSha: { type: 'string', description: 'Full SHA of the pushed branch head' },
  summary: { type: 'string' },
  blockers: strings,
})
const FINDINGS = object({
  findings: {
    type: 'array',
    items: object({
      file: { type: 'string' },
      line: { type: 'integer' },
      severity: { enum: ['blocker', 'major', 'minor'] },
      problem: { type: 'string' },
      evidence: { type: 'string' },
      fix: { type: 'string' },
    }),
  },
})
const DECISION = object({
  approved: { type: 'boolean' },
  accepted: {
    type: 'array',
    items: object({ severity: { enum: ['blocker', 'major', 'minor'] }, problem: { type: 'string' }, requiredChange: { type: 'string' } }),
  },
  rejected: { type: 'array', items: object({ problem: { type: 'string' }, reason: { type: 'string' } }) },
})
const MERGE = object({ merged: { type: 'boolean' }, detail: { type: 'string' } })

const input = args && typeof args === 'object' ? args : { feature: args }
const number = Number(input.feature)
if (!Number.isInteger(number) || number < 1) throw new Error('Pass a feature number, for example 1 or {"feature": 1, "answers": "..."}')
const feature = String(number).padStart(3, '0')

let split = []
const stop = (reason, details) => ({ status: 'needs_input', feature, reason, details, split })

phase('Spec')
const spec = await agent(
  `Write the spec for feature ${feature}. If it is ready, return its full text. If you need answers, return status needs_input with the questions.` +
    (input.answers ? `\n\nThe maintainer's answers to earlier questions:\n${JSON.stringify(input.answers)}` : ''),
  { agentType: 'spec-writer', label: `spec ${feature}`, schema: SPEC },
)
if (!spec) return stop('The spec step failed.', [])
split = spec.split
if (split.length) log(`Split off: ${split.join(', ')}`)
if (spec.status !== 'ready') return stop('The spec has open questions.', spec.questions)

let accepted = []
const rejected = []
let build
let onlyMinor = false

// Minor fixes are checked by the lead reviewer alone, with one extra round for any left at the end.
for (let round = 1; round <= MAX_ROUNDS + (onlyMinor ? 1 : 0); round++) {
  const reviewed = build && build.headSha
  build = await agent(
    `Feature ${feature}, round ${round}.\n\nSpec:\n${spec.spec}\n\n` +
      (round === 1
        ? 'Build it and open the pull request.'
        : `Fix these accepted review findings on pull request #${build.pr} and push:\n${JSON.stringify(accepted)}`),
    { agentType: 'implementer', label: `build round ${round}`, phase: 'Build', schema: BUILD },
  )
  if (!build) return stop('The build step failed.', [`Round ${round}`])
  if (build.status !== 'done' || !build.pr || !build.headSha) return stop('The build is blocked.', build.blockers)

  const target =
    `Pull request #${build.pr} for feature ${feature}, at commit ${build.headSha}, checked out in .claude/worktrees/feature-${feature}.\n\n` +
    `Spec:\n${spec.spec}\n\nImplementer's notes:\n${build.summary}\n\n` +
    `Already rejected by the lead reviewer. Raise these again only with new evidence:\n${JSON.stringify(rejected)}\n\n`

  // The lead reviewer needs every lens at once to merge duplicates.
  const names = onlyMinor ? [] : Object.keys(LENSES)
  const reviews = await parallel(
    names.map((lens) => () =>
      agent(`${target}Your lens is ${lens}. ${LENSES[lens]}`, {
        agentType: 'lens-reviewer',
        label: `${lens} round ${round}`,
        phase: 'Review',
        schema: FINDINGS,
      }),
    ),
  )
  const missing = names.filter((_, i) => !reviews[i])
  if (missing.length) return stop('Some reviews did not finish, so the change cannot be approved.', missing)

  const findings = names.flatMap((lens, i) => reviews[i].findings.map((f) => ({ lens, ...f })))
  log(onlyMinor ? `Round ${round}: the lead reviewer is checking minor fixes` : `Round ${round}: ${findings.length} findings`)

  const decision = await agent(
    `${target}Accepted last round, so check these are fixed:\n${JSON.stringify(accepted)}\n\n` +
      (onlyMinor
        ? `These were all minor, so you are the only reviewer this round. Review everything that changed since ${reviewed}.`
        : `Findings this round:\n${JSON.stringify(findings)}`),
    { agentType: 'lead-reviewer', label: `decision round ${round}`, phase: 'Review', schema: DECISION },
  )
  if (!decision) return stop('The lead review failed.', [`Round ${round}`])
  rejected.push(...decision.rejected)
  accepted = decision.accepted
  onlyMinor = accepted.length > 0 && accepted.every((f) => f.severity === 'minor')

  if (decision.approved && !accepted.length) {
    const merge = await agent(
      `Merge pull request #${build.pr}. The maintainer has approved merging once the lead reviewer approves and the checks pass, so don't ask. ` +
        'If checks are still running, wait for them for up to an hour. ' +
        `Merge only if every check has passed or been skipped and the head is still ${build.headSha}. ` +
        `Use: gh pr merge ${build.pr} --squash --match-head-commit ${build.headSha}\n` +
        'Never use --admin, change repository settings, rerun a failed check or push. If it cannot merge, return merged: false and say why.\n' +
        `After merging, confirm that GitHub shows it as merged, then remove the worktree .claude/worktrees/feature-${feature}.`,
      { label: `merge #${build.pr}`, phase: 'Merge', schema: MERGE },
    )
    if (!merge || !merge.merged) return stop('The change was approved but did not merge.', [merge ? merge.detail : 'The merge step failed.'])
    return { status: 'merged', feature, pr: build.pr, rounds: round, rejected, split }
  }
  if (!accepted.length) return stop('The lead reviewer did not approve but listed nothing to fix.', [])
}

return stop('Still not approved after the last round.', accepted.map((f) => f.problem))
