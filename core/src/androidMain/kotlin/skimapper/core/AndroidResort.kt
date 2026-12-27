package skimapper.core

import android.content.Context

/** Loads a resort package in the app's assets, storing it where Android leaves it out of backups. */
fun createResortLoader(
    context: Context,
    resort: IncludedResort,
    fault: PackageFault?,
    countryOverride: String?,
): ResortLoader = ResortLoader(
    source = object : PackageSource {
        override fun read(path: String): ByteArray =
            context.assets.open("${resort.folder}/$path").use { it.readBytes() }
    },
    storageDirectory = context.noBackupFilesDir.resolve("resorts").path,
    fault = fault,
    countryOverride = countryOverride,
    included = resort,
)
