package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.BuildConfig
import org.junit.Assert.assertFalse
import org.junit.Test

/** DELETE-001 V2 integrado en Perfil y DI, pero apagado en TODAS las variantes hasta la validacion conectada. */
class AccountDeletionFlagTest {

    @Test fun accountDeletionIsDisabledInEveryVariant() {
        assertFalse("ACCOUNT_DELETION_ENABLED debe seguir en false en ${BuildConfig.BUILD_TYPE}", BuildConfig.ACCOUNT_DELETION_ENABLED)
    }
}
