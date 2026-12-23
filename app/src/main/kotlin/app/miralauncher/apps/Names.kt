package app.miralauncher.apps

/** A readable name for an app that is not here to say what it is called. Backups often hold no more than its package. */
object Names {
    private val WHERE = setOf("com", "org", "net", "io", "co", "me", "au", "uk", "de", "fr", "jp", "nz", "eu", "us", "dev", "ai", "tv", "gov", "edu", "www", "info", "biz")
    private val FILLER = setOf("android", "app", "apps", "mobile", "client", "main", "prod", "production", "release", "free", "lite", "launcher", "phone", "player", "ui")

    fun guess(pkg: String): String {
        val parts = pkg.split('.').filter { it.isNotEmpty() }
        val name = parts.lastOrNull { it.lowercase() !in WHERE && it.lowercase() !in FILLER } ?: parts.lastOrNull() ?: return pkg
        return name.replace('_', ' ').replace(Regex("(?<=[a-z])(?=[A-Z])"), " ").replaceFirstChar(Char::uppercase)
    }
}
