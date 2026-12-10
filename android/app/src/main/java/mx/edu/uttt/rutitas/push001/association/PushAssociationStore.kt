package mx.edu.uttt.rutitas.push001.association

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PUSH_ASSOCIATION_PREFS_NAME = "rutitas_push001_association"
private const val PUSH_ASSOCIATION_SNAPSHOT_KEY = "snapshot"
private const val PUSH_ASSOCIATION_STORE_VERSION = 1

interface PushAssociationStore {
    suspend fun load(accountRef: String, installationId: String): PushAssociationIntent?

    suspend fun save(intent: PushAssociationIntent)
}

internal data class PushAssociationStoreSnapshot(
    val version: Int = PUSH_ASSOCIATION_STORE_VERSION,
    val intents: List<PushAssociationIntent> = emptyList()
)

class SharedPreferencesPushAssociationStore(
    context: Context
) : PushAssociationStore {
    private val prefs = context.applicationContext.getSharedPreferences(
        PUSH_ASSOCIATION_PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val gson = Gson()
    private val snapshotType = object : TypeToken<PushAssociationStoreSnapshot>() {}.type
    private val lock = Any()

    override suspend fun load(
        accountRef: String,
        installationId: String
    ): PushAssociationIntent? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            readSnapshot().intents.firstOrNull {
                it.accountRef == accountRef && it.installationId == installationId
            }
        }
    }

    override suspend fun save(intent: PushAssociationIntent) {
        require(intent.accountRef.isNotBlank()) {
            "accountRef must not be blank"
        }
        require(intent.installationId.isNotBlank()) {
            "installationId must not be blank"
        }
        require(intent.binding?.proofTicket == null) {
            "proofTicket storage requires a security decision"
        }
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val snapshot = readSnapshot()
                val updated = snapshot.intents.filterNot {
                    it.accountRef == intent.accountRef &&
                        it.installationId == intent.installationId
                } + intent
                val written = prefs.edit()
                    .putString(
                        PUSH_ASSOCIATION_SNAPSHOT_KEY,
                        gson.toJson(snapshot.copy(intents = updated))
                    )
                    .commit()
                check(written) {
                    "Unable to persist push association state"
                }
            }
        }
    }

    private fun readSnapshot(): PushAssociationStoreSnapshot {
        val json = prefs.getString(PUSH_ASSOCIATION_SNAPSHOT_KEY, null)
            ?: return PushAssociationStoreSnapshot()
        return gson.fromJson(json, snapshotType) ?: PushAssociationStoreSnapshot()
    }
}
