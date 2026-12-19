/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.notification

import android.app.AlertDialog
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.android.settings.R
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

data class SongHistoryItem(
    val title: String,
    val rawTitle: String,
    val artist: String,
    val album: String,
    val coverArt: String,
    val url: String,
    val favorite: Boolean,
    val timestamp: Long,
)

data class MusicService(
    val key: String,
    val labelRes: Int,
    val fallbackLabel: String,
    val packageName: String?,
)

object NowPlayingMusicAppHelper {

    const val SERVICE_ASK = ""
    const val SERVICE_SPOTIFY = "spotify"
    const val SERVICE_YT_MUSIC = "ytmusic"
    const val SERVICE_APPLE_MUSIC = "applemusic"
    const val SERVICE_YOUTUBE = "youtube"
    const val SERVICE_SOUNDCLOUD = "soundcloud"
    const val SERVICE_DEEZER = "deezer"
    const val SERVICE_AMAZON_MUSIC = "amazonmusic"
    const val SERVICE_TIDAL = "tidal"
    const val SERVICE_WEB = "web"

    val SERVICES: List<MusicService> =
        listOf(
            MusicService(
                SERVICE_SPOTIFY,
                R.string.now_playing_service_spotify,
                "Spotify",
                "com.spotify.music",
            ),
            MusicService(
                SERVICE_YT_MUSIC,
                R.string.now_playing_service_ytmusic,
                "YouTube Music",
                "com.google.android.apps.youtube.music",
            ),
            MusicService(
                SERVICE_APPLE_MUSIC,
                R.string.now_playing_service_applemusic,
                "Apple Music",
                "com.apple.android.music",
            ),
            MusicService(
                SERVICE_YOUTUBE,
                R.string.now_playing_service_youtube,
                "YouTube",
                "com.google.android.youtube",
            ),
            MusicService(SERVICE_SOUNDCLOUD, 0, "SoundCloud", "com.soundcloud.android"),
            MusicService(SERVICE_DEEZER, 0, "Deezer", "deezer.android.app"),
            MusicService(SERVICE_AMAZON_MUSIC, 0, "Amazon Music", "com.amazon.mp3"),
            MusicService(SERVICE_TIDAL, 0, "TIDAL", "com.aspiro.tidal"),
            MusicService(SERVICE_WEB, R.string.now_playing_service_web, "Web Search", null),
        )

    fun getInstalledMusicServices(context: Context): List<MusicService> =
        SERVICES.filter { it.packageName != null && isPackageInstalled(context, it.packageName) }

    fun getServiceLabel(context: Context, service: MusicService): String {
        if (service.packageName != null) {
            try {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(service.packageName, 0)
                val label = pm.getApplicationLabel(appInfo).toString()
                if (label.isNotBlank()) return label
            } catch (_: Exception) {}
        }
        return if (service.labelRes != 0) context.getString(service.labelRes) else service.fallbackLabel
    }

    private fun getServiceIcon(context: Context, service: MusicService): Drawable? {
        val pkg = service.packageName ?: return null
        return try {
            context.packageManager.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val imageExecutor = Executors.newFixedThreadPool(3)
    private val bitmapCache = LruCache<String, Bitmap>(32)

    fun loadHistory(context: Context): MutableList<SongHistoryItem> {
        val raw =
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.NOW_PLAYING_HISTORY,
            )
        if (raw.isNullOrBlank()) return mutableListOf()
        val result = mutableListOf<SongHistoryItem>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isEmpty()) continue
                val rawTitle = obj.optString("rawTitle", "").ifBlank { title }
                val artist = obj.optString("artist", "")
                val album = obj.optString("album", "")
                val coverArt = obj.optString("coverArt", "")
                val url = obj.optString("url", "")
                val favorite = obj.optBoolean("favorite", false)
                val timestamp = obj.optLong("timestamp", 0L)
                result.add(
                    SongHistoryItem(
                        title = title,
                        rawTitle = rawTitle,
                        artist = artist,
                        album = album,
                        coverArt = coverArt,
                        url = url,
                        favorite = favorite,
                        timestamp = timestamp,
                    )
                )
            }
        } catch (_: Exception) {}
        return result
    }

    fun saveHistory(context: Context, items: List<SongHistoryItem>) {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject()
                    .put("title", item.title)
                    .put("rawTitle", item.rawTitle)
                    .put("artist", item.artist)
                    .put("album", item.album)
                    .put("coverArt", item.coverArt)
                    .put("url", item.url)
                    .put("favorite", item.favorite)
                    .put("timestamp", item.timestamp)
            )
        }
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.NOW_PLAYING_HISTORY,
            array.toString(),
        )
    }

    fun toggleFavorite(context: Context, target: SongHistoryItem): Boolean {
        val items = loadHistory(context)
        var newState = !target.favorite
        var changed = false
        for (i in items.indices) {
            val item = items[i]
            if (item.timestamp == target.timestamp && item.title == target.title) {
                newState = !item.favorite
                items[i] = item.copy(favorite = newState)
                changed = true
                break
            }
        }
        if (changed) {
            saveHistory(context, items)
        }
        return newState
    }

    fun removeHistoryItem(context: Context, target: SongHistoryItem) {
        val items = loadHistory(context)
        val removed = items.removeAll {
            it.timestamp == target.timestamp && it.title == target.title
        }
        if (removed) {
            saveHistory(context, items)
        }
    }

    fun getPreferredService(context: Context): String =
        Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.NOW_PLAYING_MUSIC_APP,
        ) ?: SERVICE_ASK

    fun setPreferredService(context: Context, serviceKey: String) {
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.NOW_PLAYING_MUSIC_APP,
            serviceKey,
        )
    }

    fun getServiceDisplayName(context: Context, serviceKey: String): String {
        val match = SERVICES.firstOrNull { it.key == serviceKey }
        return if (match != null) {
            getServiceLabel(context, match)
        } else {
            context.getString(R.string.now_playing_service_ask)
        }
    }

    fun isPackageInstalled(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun openSong(context: Context, item: SongHistoryItem) {
        showPlayWithDialog(context, item)
    }

    fun openSongInService(context: Context, item: SongHistoryItem, serviceKey: String) {
        val searchTerm = "${item.rawTitle.ifBlank { item.title }} ${item.artist}".trim()
        val encoded = Uri.encode(searchTerm)
        val (uri, pkg) =
            when (serviceKey) {
                SERVICE_SPOTIFY ->
                    Uri.parse("https://open.spotify.com/search/$encoded") to "com.spotify.music"
                SERVICE_YT_MUSIC ->
                    Uri.parse("https://music.youtube.com/search?q=$encoded") to
                        "com.google.android.apps.youtube.music"
                SERVICE_APPLE_MUSIC ->
                    Uri.parse("https://music.apple.com/search?term=$encoded") to
                        "com.apple.android.music"
                SERVICE_YOUTUBE ->
                    Uri.parse("https://www.youtube.com/results?search_query=$encoded") to
                        "com.google.android.youtube"
                SERVICE_SOUNDCLOUD ->
                    Uri.parse("https://soundcloud.com/search?q=$encoded") to "com.soundcloud.android"
                SERVICE_DEEZER ->
                    Uri.parse("https://www.deezer.com/search/$encoded") to "deezer.android.app"
                SERVICE_AMAZON_MUSIC ->
                    Uri.parse("https://music.amazon.com/search/$encoded") to "com.amazon.mp3"
                SERVICE_TIDAL ->
                    Uri.parse("https://listen.tidal.com/search?q=$encoded") to "com.aspiro.tidal"
                else -> {
                    val fallback =
                        item.url.ifBlank { "https://www.google.com/search?q=$encoded" }
                    Uri.parse(fallback) to null
                }
            }

        if (pkg != null && isPackageInstalled(context, pkg)) {
            val viewIntent = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg)
            if (viewIntent.resolveActivity(context.packageManager) != null) {
                try {
                    context.startActivity(viewIntent)
                    return
                } catch (_: Exception) {}
            }
            val mediaSearchIntent =
                Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(pkg)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                    putExtra(MediaStore.EXTRA_MEDIA_TITLE, item.rawTitle.ifBlank { item.title })
                    putExtra(MediaStore.EXTRA_MEDIA_ARTIST, item.artist)
                    putExtra(SearchManager.QUERY, searchTerm)
                }
            if (mediaSearchIntent.resolveActivity(context.packageManager) != null) {
                try {
                    context.startActivity(mediaSearchIntent)
                    return
                } catch (_: Exception) {}
            }
        }

        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {}
    }

    fun shareSong(context: Context, item: SongHistoryItem) {
        val text =
            buildString {
                append(item.title)
                if (item.artist.isNotBlank()) {
                    append(" — ")
                    append(item.artist)
                }
                if (item.url.isNotBlank()) {
                    append("\n")
                    append(item.url)
                }
            }
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
        context.startActivity(Intent.createChooser(intent, item.title))
    }

    fun showPlayWithDialog(context: Context, item: SongHistoryItem) {
        val installed = getInstalledMusicServices(context)
        val options =
            if (installed.isNotEmpty()) {
                installed
            } else {
                listOf(SERVICES.last()) // Web Search fallback when no music app is installed
            }

        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = Math.round(value * density)

        val adapter =
            object : ArrayAdapter<MusicService>(context, 0, options) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val service = options[position]
                    val row =
                        (convertView as? LinearLayout)
                            ?: LinearLayout(context).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                setPadding(dp(24), dp(12), dp(24), dp(12))
                                addView(
                                    ImageView(context).apply {
                                        scaleType = ImageView.ScaleType.FIT_CENTER
                                    },
                                    LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                                        marginEnd = dp(16)
                                    },
                                )
                                addView(
                                    TextView(context).apply {
                                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                                    },
                                    LinearLayout.LayoutParams(
                                        0,
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                        1f,
                                    ),
                                )
                            }
                    val iconView = row.getChildAt(0) as ImageView
                    val labelView = row.getChildAt(1) as TextView
                    val appIcon = getServiceIcon(context, service)
                    if (appIcon != null) {
                        iconView.setImageDrawable(appIcon)
                        iconView.visibility = View.VISIBLE
                    } else {
                        iconView.setImageResource(R.drawable.ic_now_playing_note)
                        iconView.visibility = View.VISIBLE
                    }
                    labelView.text = getServiceLabel(context, service)
                    return row
                }
            }

        AlertDialog.Builder(context)
            .setTitle(R.string.now_playing_choose_music_app)
            .setAdapter(adapter) { _, which ->
                openSongInService(context, item, options[which].key)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun showChooseDefaultServiceDialog(context: Context, onChanged: () -> Unit) {
        val current = getPreferredService(context)
        val keys = mutableListOf(SERVICE_ASK)
        val labels = mutableListOf(context.getString(R.string.now_playing_service_ask))
        for (service in getInstalledMusicServices(context)) {
            keys.add(service.key)
            labels.add(getServiceLabel(context, service))
        }
        keys.add(SERVICE_WEB)
        labels.add(context.getString(R.string.now_playing_service_web))
        val checkedIndex = keys.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(context)
            .setTitle(R.string.now_playing_default_player_title)
            .setSingleChoiceItems(labels.toTypedArray(), checkedIndex) { dialog, which ->
                setPreferredService(context, keys[which])
                dialog.dismiss()
                onChanged()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun loadCoverArt(url: String, callback: (Bitmap?) -> Unit) {
        if (url.isBlank()) {
            callback(null)
            return
        }
        bitmapCache.get(url)?.let { cached ->
            callback(cached)
            return
        }
        imageExecutor.execute {
            var bitmap: Bitmap? = null
            var conn: HttpURLConnection? = null
            try {
                conn =
                    (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { stream -> bitmap = BitmapFactory.decodeStream(stream) }
                }
                bitmap?.let { bitmapCache.put(url, it) }
            } catch (_: Exception) {
                bitmap = null
            } finally {
                conn?.disconnect()
            }
            mainHandler.post { callback(bitmap) }
        }
    }
}
