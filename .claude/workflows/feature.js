export const meta = {
  name: 'feature',
  description: 'Take one GitHub issue through spec, build, six-lens review and merge',
  whenToUse: 'When the maintainer asks to build a specific issue. Pass the issue number.',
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
  accepted: { type: 'array', items: object({ problem: { type: 'string' }, requiredChange: { type: 'string' } }) },
  rejected: { type: 'array', items: object({ problem: { type: 'string' }, reason: { type: 'string' } }) },
})
const MERGE = object({ merged: { type: 'boolean' }, detail: { type: 'string' } })

const issue = Number(args && typeof args === 'object' ? args.issue : args)
if (!Number.isInteger(issue) || issue < 1) throw new Error('Pass an issue number, for example 12 or {"issue": 12}')

const label = (add) =>
  `Set the issue's pipeline label to "${add}" and remove any other pipeline label (idea, ready, building, needs-input, merged, qa-passed, qa-failed).`

async function stop(reason, details) {
  await agent(
    `Issue #${issue} needs the maintainer. Post one short issue comment giving the reason and every item below, then: ${label('needs-input')}\n` +
      `Do nothing else.\nReason: ${reason}\nItems: ${JSON.stringify(details)}`,
    { label: 'ask maintainer', effort: 'low' },
  )
  return { status: 'needs_input', issue, reason, details }
}

phase('Spec')
const spec = await agent(
  `Write the spec for issue #${issue}. If it is ready, post it as an issue comment starting "## Spec" (or update the existing one) and: ${label('building')}\n` +
    'If you need answers, return status needs_input with the questions and post nothing.',
  { agentType: 'spec-writer', label: `spec #${issue}`, schema: SPEC },
)
if (!spec) return stop('The spec step failed.', [])
if (spec.status !== 'ready') return stop('The spec has open questions.', spec.questions)

let accepted = []
const rejected = []
let build

for (let round = 1; round <= MAX_ROUNDS; round++) {
  build = await agent(
    `Issue #${issue}, round ${round}.\n\nSpec:\n${spec.spec}\n\n` +
      (round === 1
        ? 'Build it and open the pull request.'
        : `Fix these accepted review findings on pull request #${build.pr} and push:\n${JSON.stringify(accepted)}`),
    { agentType: 'implementer', label: `build round ${round}`, phase: 'Build', schema: BUILD },
  )
  if (!build) return stop('The build step failed.', [`Round ${round}`])
  if (build.status !== 'done' || !build.pr || !build.headSha) return stop('The build is blocked.', build.blockers)

  const target =
    `Pull request #${build.pr} for issue #${issue}, at commit ${build.headSha}, checked out in .claude/worktrees/issue-${issue}.\n\n` +
    `Spec:\n${spec.spec}\n\nImplementer's notes:\n${build.summary}\n\n` +
    `Already rejected by the lead reviewer. Raise these again only with new evidence:\n${JSON.stringify(rejected)}\n\n`

  // The lead reviewer needs every lens at once to merge duplicates.
  const names = Object.keys(LENSES)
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
  log(`Round ${round}: ${findings.length} findings`)

  const decision = await agent(
    `${target}Accepted last round, so check these are fixed:\n${JSON.stringify(accepted)}\n\nFindings this round:\n${JSON.stringify(findings)}`,
    { agentType: 'lead-reviewer', label: `decision round ${round}`, phase: 'Review', schema: DECISION },
  )
  if (!decision) return stop('The lead review failed.', [`Round ${round}`])
  rejected.push(...decision.rejected)
  accepted = decision.accepted

  if (decision.approved && !accepted.length) {
    const merge = await agent(
      `Merge pull request #${build.pr} only if its head is still ${build.headSha} and no check is failing or pending. ` +
        `Use: gh pr merge ${build.pr} --squash --match-head-commit ${build.headSha}\n` +
        'Never use --admin, change repository settings or push. If it cannot merge, return merged: false and say why.\n' +
        `After merging, confirm that GitHub shows it as merged, then remove the worktree .claude/worktrees/issue-${issue} and: ${label('merged')}`,
      { label: `merge #${build.pr}`, phase: 'Merge', schema: MERGE },
    )
    if (!merge || !merge.merged) return stop('The change was approved but did not merge.', [merge ? merge.detail : 'The merge step failed.'])
    return { status: 'merged', issue, pr: build.pr, rounds: round, rejected }
  }
  if (!accepted.length) return stop('The lead reviewer did not approve but listed nothing to fix.', [])
}

return stop(`Still not approved after ${MAX_ROUNDS} rounds.`, accepted.map((f) => f.problem))
