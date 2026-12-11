package com.meshconnect.link.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.Log
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import com.google.gson.Gson
import com.meshconnect.link.entity.LinkConfiguration

/**
 * Stores a [LinkConfiguration] in [LinkSession] in the app's default process,
 * where [LinkActivity] runs, whichever process calls [put]. A host app may
 * launch Link from an activity declared with `android:process`; without this
 * hop the session would live in that process and [LinkActivity] would not
 * find it.
 *
 * The provider is not exported, so only this app's own UID can call it, and
 * the UID is checked again here. An Intent cannot reach it at all.
 */
internal class LinkSessionProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle? {
        val config =
            extras
                ?.getString(EXTRA_CONFIG)
                ?.takeIf { method == METHOD_PUT && Binder.getCallingUid() == Process.myUid() }
                ?.let { runCatching { gson.fromJson(it, LinkConfiguration::class.java) }.getOrNull() }
        return config?.let { bundleOf(EXTRA_KEY to LinkSession.put(it)) }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        /** Must match `android:authorities` in the SDK manifest. */
        const val AUTHORITY_SUFFIX = ".meshlink.session"

        private const val METHOD_PUT = "put"
        private const val EXTRA_CONFIG = "config"
        private const val EXTRA_KEY = "key"
        private const val TAG = "MeshSDK"
        private val gson = Gson()

        /**
         * Stores [config] in the process that runs [LinkActivity] and returns its
         * session key. If the provider can't be reached or gives no key, logs why
         * and stores [config] in this process instead, which is enough when Link
         * runs in this process too.
         */
        fun put(
            context: Context,
            config: LinkConfiguration,
        ): String {
            val key =
                runCatching {
                    val uri = "content://${context.packageName}$AUTHORITY_SUFFIX".toUri()
                    val extras = bundleOf(EXTRA_CONFIG to gson.toJson(config))
                    context.contentResolver.call(uri, METHOD_PUT, null, extras)?.getString(EXTRA_KEY)
                }.onFailure { Log.e(TAG, "LinkSessionProvider is unreachable", it) }
                    .getOrNull()
            if (key == null) Log.w(TAG, "LinkSessionProvider gave no session; storing it in this process")
            return key ?: LinkSession.put(config)
        }
    }
}
