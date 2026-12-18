package dev.embersmith.app.data.provider

import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.net.ProviderException

/** Proves a key works before it is stored, so "Connected" never lies. */
interface KeyValidator {
    suspend fun validate(provider: ProviderId, key: String, accountId: String?)
}

class RemoteKeyValidator(
    private val clients: Map<ProviderId, LlmClient>,
) : KeyValidator {

    override suspend fun validate(provider: ProviderId, key: String, accountId: String?) {
        val client = clients[provider]
            ?: throw ProviderException(ProviderErrorKind.BadResponse, "Provider not supported")
        client.validate(StoredCredential(provider = provider, key = key, accountId = accountId))
    }
}
