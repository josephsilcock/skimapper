package skimapper.core

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSLibraryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

/**
 * Loads a resort package in the app's bundle, storing it in a folder that is left out of backups.
 *
 * The folder is in Library and not Library/Application Support, because that name has a space in it, which would
 * need escaping in the map's file addresses. iOS can move the app's folders, so this looks them up at each launch.
 */
@OptIn(ExperimentalForeignApi::class)
fun createResortLoader(resort: IncludedResort, fault: PackageFault?, countryOverride: String?): ResortLoader {
    val library = NSFileManager.defaultManager.URLsForDirectory(NSLibraryDirectory, NSUserDomainMask).first() as NSURL
    val storage = library.URLByAppendingPathComponent("resorts", isDirectory = true)!!
    NSFileManager.defaultManager.createDirectoryAtURL(storage, true, null, null)
    storage.setResourceValue(true, NSURLIsExcludedFromBackupKey, null)

    val bundled = Path(NSBundle.mainBundle.resourcePath!!, resort.folder)
    return ResortLoader(
        source = object : PackageSource {
            override fun read(path: String): ByteArray =
                SystemFileSystem.source(Path(bundled, path)).buffered().use { it.readByteArray() }
        },
        storageDirectory = storage.path!!,
        fault = fault,
        countryOverride = countryOverride,
        included = resort,
    )
}
