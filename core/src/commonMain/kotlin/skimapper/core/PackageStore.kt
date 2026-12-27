package skimapper.core

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Lists every file in a package. A new version number makes the apps copy the package again. */
@Serializable
internal data class PackageManifest(
    val version: String,
    /** The SHA-256 checksum of each file, by its path within the package. */
    val files: Map<String, String>,
    /** The area that the base map covers. The format doesn't need it, but the apps can't show a resort without it. */
    val baseMapArea: MapArea? = null,
) {
    fun encode(): ByteArray = Json.encodeToString(this).encodeToByteArray()

    companion object {
        const val PATH = "manifest.json"
        fun decode(bytes: ByteArray): PackageManifest = Json.decodeFromString(bytes.decodeToString())
    }
}

/** Keeps one resort package in the app's private storage. */
internal class PackageStore(private val source: PackageSource, parent: Path, name: String) {
    private val files = SystemFileSystem
    private val stored = Path(parent, name)
    private val partial = Path(parent, "$name.partial")

    val location: String get() = stored.toString()

    /**
     * Makes sure that an undamaged copy of the source's package is stored.
     *
     * @return true if it had to be copied, or false if it was already there.
     */
    fun prepare(): Boolean {
        val manifest = PackageManifest.decode(source.read(PackageManifest.PATH))
        if (isStored(manifest)) return false
        copy(manifest)
        return true
    }

    fun read(path: String): ByteArray = readFile(Path(stored, path))

    fun readManifest(): PackageManifest = PackageManifest.decode(read(PackageManifest.PATH))

    fun delete() = deleteTree(stored)

    private fun isStored(manifest: PackageManifest): Boolean = try {
        readManifest() == manifest &&
            manifest.files.all { (path, checksum) -> sha256(read(path)) == checksum }
    } catch (_: Exception) {
        // Anything missing or unreadable means the package has to be copied again.
        false
    }

    /** Builds the copy in a separate folder and moves it into place at the end, so a part-made copy never counts. */
    private fun copy(manifest: PackageManifest) {
        deleteTree(partial)
        files.createDirectories(partial)
        for ((path, checksum) in manifest.files) {
            val bytes = source.read(path)
            check(sha256(bytes) == checksum) { "$path doesn't match its checksum" }
            writeFile(Path(partial, path), bytes)
        }
        writeFile(Path(partial, PackageManifest.PATH), manifest.encode())
        deleteTree(stored)
        files.atomicMove(partial, stored)
    }

    private fun readFile(path: Path): ByteArray = files.source(path).buffered().use { it.readByteArray() }

    private fun writeFile(path: Path, bytes: ByteArray) {
        path.parent?.let { files.createDirectories(it) }
        files.sink(path).buffered().use { it.write(bytes) }
    }

    private fun deleteTree(path: Path) {
        if (files.metadataOrNull(path)?.isDirectory == true) files.list(path).forEach(::deleteTree)
        files.delete(path, mustExist = false)
    }
}

/** The SHA-256 checksum as lowercase hexadecimal. */
internal expect fun sha256(bytes: ByteArray): String
