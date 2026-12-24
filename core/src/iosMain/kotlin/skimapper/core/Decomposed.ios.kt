package skimapper.core

import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping

@Suppress("CAST_NEVER_SUCCEEDS") // Kotlin's String is an NSString on iOS.
internal actual fun decomposed(text: String): String = (text as NSString).decomposedStringWithCanonicalMapping
