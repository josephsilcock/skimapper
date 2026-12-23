package skimapper.core

actual fun environmentVariable(name: String): String? = System.getenv(name)
