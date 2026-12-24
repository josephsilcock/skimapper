package skimapper.job

/** What OpenSkiData puts between the names of a run's ways and relations. It can also be part of a single name. */
private const val SEPARATOR = ", "

private val SKI_TOURING = Regex("""(skitour|randonnée à ski)[\s\p{Z}]*:""", RegexOption.IGNORE_CASE)

internal fun nameParts(name: String?): List<String> = name?.split(SEPARATOR).orEmpty()

/**
 * Leaves each run's own name, without those of the trails and routes it is part of, where [runs] prove which that is.
 * The rule is in docs/features/028-resort-names.md.
 */
internal fun withOwnNames(runs: List<SourceLine>): List<SourceLine> {
    val relationNames = runs.flatMap { run -> run.relations.map { it to nameParts(run.name).toSet() } }
        .groupBy({ it.first }, { it.second })
        .filterValues { it.size > 1 }
        .mapValues { (_, names) -> names.reduce(Set<String>::intersect) }
    return runs.map { run ->
        val parts = nameParts(run.name).filterNot { SKI_TOURING.matchesAt(it, 0) }
        val known = run.relations.mapNotNull { relationNames[it] }
        val own = if (known.size == run.relations.size) parts - known.flatten().toSet() else parts
        run.copy(name = own.ifEmpty { parts }.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR))
    }
}
