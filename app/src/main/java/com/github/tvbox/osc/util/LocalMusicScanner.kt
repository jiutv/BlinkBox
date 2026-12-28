package com.github.tvbox.osc.util

import android.content.Context
import android.provider.MediaStore
import com.github.tvbox.osc.util.LOG

/**
 * 本地音乐扫描：通过 MediaStore 读取设备上的音频文件，落成 [MusicLibraryStore.Song]。
 * 仅取时长 > 30 秒的曲目，按最近修改时间排序，失败返回空列表。
 */
object LocalMusicScanner {

    fun scan(context: Context): List<MusicLibraryStore.Song> {
        val result = ArrayList<MusicLibraryStore.Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_MODIFIED
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 30000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
        var cursor: android.database.Cursor? = null
        try {
            cursor = context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            ) ?: return emptyList()
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val title = cursor.getString(titleCol) ?: continue
                val artist = cursor.getString(artistCol).orEmpty()
                val path = cursor.getString(dataCol).orEmpty()
                if (path.isEmpty()) continue
                // 直接用 file:// 绝对路径，播放器能当本地文件打开，比 content:// URI 更稳
                val url = "file://$path"
                val song = MusicLibraryStore.Song(
                    id = MusicLibraryStore.songId("local", title, artist, url),
                    title = title,
                    artist = artist.ifBlank { "本地音乐" },
                    url = url,
                    artwork = "",
                    sourceKey = "local"
                )
                result.add(song)
            }
        } catch (th: Throwable) {
            LOG.e("echo-local-music scan error: " + th.message)
        } finally {
            cursor?.close()
        }
        return result
    }
}
