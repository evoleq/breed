package org.evoleq.breed.archive

/** A local deny-check supplements exact-byte owner approval; it cannot establish absence of secrets. */
internal object RescuePolicy {
    private val secret = Regex("(?is)AGE-SECRET-KEY-|-----BEGIN[^\\r\\n]{0,40}PRIVATE KEY-----|" +
        "\\bBearer\\s+\\S+|\\b(?:password|api[_-]?key|access[_-]?token|secret)\\s*[=:]\\s*[^\\s]+")
    private val blockedSegments = setOf(".ssh", ".aws", ".codex", ".claude", "credentials", "auth.json", ".env")

    fun checkPath(path: java.nio.file.Path) {
        val name = path.fileName.toString().lowercase()
        if (path.any { it.toString().lowercase() in blockedSegments } ||
            listOf(".properties", ".key", ".pem", ".p12", ".pfx").any(name::endsWith))
            throw RescueFailure(RescueCode.POLICY_BLOCKED)
    }

    fun checkContent(bytes: ByteArray) {
        if (secret.containsMatchIn(bytes.toString(Charsets.UTF_8))) throw RescueFailure(RescueCode.POLICY_BLOCKED)
    }
}
