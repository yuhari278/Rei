package app.tunebox.core.data

import app.tunebox.core.innertube.AccountParser
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.SignedOutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.IOException

/** Signing in and out, and keeping the account's name and photo current. */
class AccountRepository(
    private val store: AccountStore,
    private val innerTube: InnerTubeClient,
) {
    val account: Flow<Account?> = store.account

    /**
     * Save a fresh sign-in and check it with YouTube Music. If YouTube doesn't see a signed-in
     * account, nothing is kept and this throws.
     */
    suspend fun signIn(credentials: AuthCredentials) {
        store.signIn(credentials, info = null)
        val menu = try {
            AccountParser.accountMenu(innerTube.accountMenu())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            store.signOut()
            throw IOException("Couldn't check the sign-in with YouTube Music: ${e.message}", e)
        }
        if (menu == null) {
            store.signOut()
            throw IOException("YouTube Music didn't accept the sign-in. Try again.")
        }
        store.updateInfo(AccountInfo(menu.name, menu.handle, menu.photoUrl))
    }

    /** On app start: refresh the name and photo, and notice a session that has ended. */
    suspend fun refresh() {
        val account = store.account.first() ?: return
        if (account.expired) return
        try {
            val menu = AccountParser.accountMenu(innerTube.accountMenu())
            if (menu == null) store.markExpired() else store.updateInfo(AccountInfo(menu.name, menu.handle, menu.photoUrl))
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignedOutException) {
            // Already marked expired by the client.
        } catch (e: Exception) {
            // Offline or a hiccup: keep what we have.
        }
    }

    suspend fun signOut() = store.signOut()
}
