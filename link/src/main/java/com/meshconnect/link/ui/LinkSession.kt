package com.meshconnect.link.ui

import com.meshconnect.link.entity.LinkConfiguration
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Hands a [LinkConfiguration] from [LinkActivity.getLinkIntent] to
 * [LinkActivity] in the app's default process (through [LinkSessionProvider]
 * when Link is launched from another process), so the Intent carries only a
 * random one-time key. An Intent built anywhere else has no valid key and cannot set
 * the token, access tokens, whitelist flag or any other option.
 *
 * The configuration never leaves memory: it is not written to the Intent or to
 * saved state, so it is gone after process death, as is the single-use token.
 */
internal object LinkSession {
    /**
     * [LinkExit.errorMessage] when [LinkActivity] has no configuration: the
     * Intent was not built by [LinkActivity.getLinkIntent], or the app's process
     * was killed while Link was open. The host should launch again with a new
     * link token.
     */
    const val NOT_FOUND = "Link session not found (session_restart_required)"

    private const val KEY_BYTES = 16

    private val random = SecureRandom()
    private val configs = ConcurrentHashMap<String, LinkConfiguration>()

    /** Stores [config] and returns the key that [take] needs to get it back. */
    fun put(config: LinkConfiguration): String {
        val bytes = ByteArray(KEY_BYTES).also(random::nextBytes)
        val key = bytes.joinToString("") { "%02x".format(it) }
        configs[key] = config
        return key
    }

    /** Returns and removes the configuration for [key], or `null` if there is none. */
    fun take(key: String?): LinkConfiguration? = key?.let(configs::remove)
}
