package org.evoleq.breed.bridge

private val clientIdPattern = Regex("[a-z][a-z0-9-]{0,62}")

@JvmInline
value class ClientId(val value: String) {
    init { require(clientIdPattern.matches(value)) { "Invalid client identifier" } }
}

/** Injected routing policy, not credentials or proof of identity. */
class ServerConfig(clientIds: Collection<ClientId>) {
    private val allowedClients = clientIds.toSet()

    init {
        require(allowedClients.isNotEmpty()) { "At least one client must be configured" }
        require(allowedClients.size == clientIds.size) { "Duplicate client identifiers" }
    }

    fun permits(client: ClientId): Boolean = client in allowedClients
}

/** Injected by the local operator; never replaced by a remote request. */
data class ClientConfig(val client: ClientId)
