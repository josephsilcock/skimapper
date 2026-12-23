package skimapper.core

/** Where a resort package is copied from. For now that is always the app itself. */
interface PackageSource {
    /** Reads a whole file, given its path within the package. Throws if it can't. */
    fun read(path: String): ByteArray
}
