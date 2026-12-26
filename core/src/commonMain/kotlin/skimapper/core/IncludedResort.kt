package skimapper.core

/** The resort packages that an app can include. [folder] is where each is in the app, and in its private storage. */
enum class IncludedResort(internal val folder: String) {
    VERBIER("verbier"),

    /** A small part of Verbier that never changes, for the tests. Only debug builds have it. */
    TRIAL("trial"),
    ;

    companion object {
        /** @throws IllegalArgumentException for an unknown option, so that a test can't open the wrong resort. */
        fun fromOption(option: String?): IncludedResort = when (option) {
            null -> VERBIER
            TRIAL.folder -> TRIAL
            else -> throw IllegalArgumentException("Unknown resort: $option")
        }
    }
}
