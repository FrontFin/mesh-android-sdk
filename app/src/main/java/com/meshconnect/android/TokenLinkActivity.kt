package com.meshconnect.android

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Receives `mesh-android://link?token=<link token>`, sent by mesh-link-token-cli
 * as the `android` app, and opens [LinkExampleActivity] with the token, which
 * fills the field and launches Link. `CLEAR_TOP` closes a Link session already
 * open first. A link without a token only brings the app back.
 *
 * Separate from [DeepLinkActivity], the return-link trampoline the README
 * documents, so that one stays as integrators copy it.
 */
class TokenLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // From Recents, Android replays the link that first started the app, with a spent token.
        val fromRecents = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        when {
            !fromRecents && linkToken(intent.data) != null ->
                startActivity(
                    Intent(this, LinkExampleActivity::class.java)
                        .setData(intent.data)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )

            isTaskRoot -> startActivity(Intent(this, LinkExampleActivity::class.java))
        }
        finish()
    }

    companion object {
        /**
         * The link token of `mesh-android://link?token=…`, or `null` for any other
         * link. Never log it.
         */
        fun linkToken(data: Uri?): String? {
            if (data?.scheme != "mesh-android" || data.host != "link") return null
            // A link token is base64 and holds no spaces: a space is a `+` that was not percent-encoded.
            return data.getQueryParameter("token")?.trim()?.replace(' ', '+')?.takeIf { it.isNotEmpty() }
        }
    }
}
