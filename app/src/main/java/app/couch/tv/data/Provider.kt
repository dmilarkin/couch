package app.couch.tv.data

import app.couch.tv.CouchApp
import app.couch.tv.CrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.ceil

/** What Couch knows about the IPTV provider right now, in plain words for Home. */
data class ProviderStatus(
    /** Something is wrong (can't reach the server, login refused, subscription expired). */
    val problem: String? = null,
    /** The subscription ends within a week. */
    val expiry: String? = null,
)

/**
 * Checks the provider when Couch comes on screen (at most every ten minutes) and after playback
 * fails to connect, so Home can say plainly what's wrong instead of showing rows that won't play.
 * The same check refreshes the account details, so the expiry date stays current.
 */
class Provider(private val app: CouchApp) {

    private val _status = MutableStateFlow(ProviderStatus(expiry = expiryNote(app.prefs.account)))
    val status: StateFlow<ProviderStatus> = _status

    @Volatile
    private var checkedAt = 0L

    fun check(force: Boolean = false) {
        if (!app.prefs.config.value.isConfigured) return
        val now = System.currentTimeMillis()
        if (!force && now - checkedAt < 10 * 60_000L) return
        checkedAt = now
        app.scope.launch(Dispatchers.IO) {
            val x = app.repo.xtream() ?: return@launch
            val problem = try {
                app.prefs.account = x.login()
                null
            } catch (e: XtreamException) {
                plain(e.message ?: "")
            } catch (e: java.io.IOException) {
                "Can't reach your IPTV provider right now. Check the TV's internet connection; if that's fine, the provider's server may be down. Couch keeps trying."
            } catch (e: Exception) {
                null
            }
            if (problem != null && problem != _status.value.problem) CrashLog.note("Provider check: $problem")
            _status.value = ProviderStatus(problem, expiryNote(app.prefs.account))
        }
    }

    companion object {
        private const val DAY = 86_400_000L

        /** "Your IPTV subscription ends in 3 days (Dec 12, 2026)." when it's within a week. */
        fun expiryNote(acc: Account?, now: Long = System.currentTimeMillis()): String? {
            val exp = acc?.expires?.takeIf { it > 0 } ?: return null
            val left = exp * 1000 - now
            if (left > 7 * DAY) return null
            val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(exp * 1000))
            return when {
                left <= 0 -> "Your IPTV subscription ended on $date. Renew it with your provider."
                left < DAY -> "Your IPTV subscription ends today. Renew it with your provider to keep watching."
                else -> {
                    val days = ceil(left / DAY.toDouble()).toInt()
                    "Your IPTV subscription ends in $days day${if (days == 1) "" else "s"} ($date)."
                }
            }
        }

        /** The provider's answer, said plainly. */
        fun plain(msg: String): String = when {
            msg.startsWith("Wrong username") || msg.contains("refused the login") ->
                "Your provider no longer accepts the login. The subscription may have ended or the password changed. Update it from your phone: Settings > IPTV account."
            msg.startsWith("Your subscription status") ->
                "$msg, according to your provider. Renew it with them and Couch will work again."
            msg.startsWith("Server error") ->
                "Your provider's server is having trouble (${msg.substringAfter("(").substringBefore(")")}). Try again in a few minutes."
            else -> msg
        }
    }
}
