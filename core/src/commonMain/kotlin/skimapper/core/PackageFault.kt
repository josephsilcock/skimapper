package skimapper.core

/** Ways that a debug build can break the package, to check what the app does about it. */
enum class PackageFault(val option: String) {
    UNREADABLE("unreadable"),

    /** Only the first load fails, so that trying again works. */
    UNREADABLE_ONCE("unreadable-once"),
    NO_RUNS_OR_LIFTS("empty"),
    NO_ROUTE("no-route"),
    BROKEN_STYLE("broken-style"),

    /** The style asks for its font from the web, at a host that can't exist, to check that requests are counted. */
    ONLINE_FONT("online-font"),
    ;

    companion object {
        /** @throws IllegalArgumentException for an unknown option, so that a mistyped check can't seem to pass. */
        fun fromOption(option: String?): PackageFault? = option?.let {
            requireNotNull(entries.find { fault -> fault.option == it }) { "Unknown package fault: $it" }
        }
    }
}

/** Passes on a package with one fault in it. Its version differs, so the next normal launch copies the good one. */
internal class FaultyPackageSource(private val source: PackageSource, private val fault: PackageFault) : PackageSource {
    /** Each load starts by reading the manifest. */
    private var loads = 0
    private val isUnreadable: Boolean
        get() = fault == PackageFault.UNREADABLE || (fault == PackageFault.UNREADABLE_ONCE && loads == 1)

    override fun read(path: String): ByteArray = when (path) {
        PackageManifest.PATH -> manifest().encode()
        else -> changed(path)
    }

    private fun manifest(): PackageManifest {
        loads++
        val manifest = PackageManifest.decode(source.read(PackageManifest.PATH))
        return PackageManifest(
            version = "${manifest.version}-${fault.option}",
            // Left wrong for the unreadable package, because failing the checksum is the fault.
            files = if (isUnreadable) {
                manifest.files
            } else {
                manifest.files.mapValues { (path, _) -> sha256(changed(path)) }
            },
        )
    }

    private fun changed(path: String): ByteArray {
        val bytes = source.read(path)
        return when {
            fault == PackageFault.BROKEN_STYLE && path == STYLE_PATH -> bytes.copyOf(bytes.size / 2)
            fault == PackageFault.ONLINE_FONT && path == STYLE_PATH -> withOnlineFont(bytes.decodeToString()).encodeToByteArray()
            path != RESORT_PATH -> bytes
            isUnreadable -> bytes.copyOf(bytes.size / 2)
            fault == PackageFault.NO_RUNS_OR_LIFTS ->
                ResortFile.decode(bytes).copy(runs = emptyList(), lifts = emptyList()).encode()
            fault == PackageFault.NO_ROUTE -> ResortFile.decode(bytes).copy(walkingLinks = emptyList()).encode()
            else -> bytes
        }
    }

    private fun withOnlineFont(style: String): String {
        val stored = "file://{package}/fonts/"
        check(stored in style) { "The style has no font to change" }
        return style.replace(stored, "https://example.invalid/fonts/")
    }
}
