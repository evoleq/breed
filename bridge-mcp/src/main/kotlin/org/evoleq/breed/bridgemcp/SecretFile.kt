package org.evoleq.breed.bridgemcp

import java.nio.file.Files
import java.nio.file.Path

object SecretFile {
    fun read(path: String): String {
        val secret = Files.readString(Path.of(path)).trim()
        require(secret.matches(Regex("[0-9a-f]{64}"))) { "secret file has invalid format" }
        return secret
    }
}
