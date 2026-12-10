package mx.edu.uttt.rutitas.push001.association

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.push001.PushP256KeyManager

interface PushAssociationKeySource {
    suspend fun prepare(): PushAssociationKey
}

class AndroidPushAssociationKeySource(
    private val keyManager: PushP256KeyManager
) : PushAssociationKeySource {
    override suspend fun prepare(): PushAssociationKey = withContext(Dispatchers.IO) {
        val provision = keyManager.ensureKey()
        PushAssociationKey(
            installationId = provision.key.installationId,
            keyDigest = provision.key.publicKeySha256Hex
        )
    }
}
