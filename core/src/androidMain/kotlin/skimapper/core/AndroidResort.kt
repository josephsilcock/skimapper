package skimapper.core

import android.content.Context

/** Loads the resort package in the app's assets, storing it where Android leaves it out of backups. */
fun createResortLoader(context: Context, fault: PackageFault?, countryOverride: String?): ResortLoader = ResortLoader(
    source = object : PackageSource {
        override fun read(path: String): ByteArray = context.assets.open("verbier/$path").use { it.readBytes() }
    },
    storageDirectory = context.noBackupFilesDir.resolve("resorts").path,
    fault = fault,
    countryOverride = countryOverride,
)
