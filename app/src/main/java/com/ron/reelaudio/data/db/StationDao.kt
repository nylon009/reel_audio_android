package com.ron.reelaudio.data.db

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.os.SystemClock
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil

/**
 * Data-access layer for stations and local categories.
 * All methods are blocking and must be called off the main thread by repositories.
 */
class StationDao(context: Context) {
    private val helper = StationDatabaseHelper(context)

    fun getFavorites(): List<RadioStation> =
        query("SELECT * FROM station WHERE isFavorite = 1 ORDER BY name COLLATE NOCASE ASC")

    fun getChannels(): List<RadioStation> =
        query("SELECT * FROM station ORDER BY mytag COLLATE NOCASE ASC, name COLLATE NOCASE ASC")

    fun getMytags(): List<String> {
        val tags = mutableListOf<String>()
        helper.readableDatabase.rawQuery(
            """
            SELECT name FROM (
                SELECT name FROM radio_category WHERE name IS NOT NULL AND name != ''
                UNION
                SELECT DISTINCT mytag AS name FROM station
                WHERE source = 0 AND mytag IS NOT NULL AND mytag != ''
            ) ORDER BY name COLLATE NOCASE ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val tag = cursor.getString(0).orEmpty()
                if (tag.isNotBlank()) tags.add(tag)
            }
        }
        var hasEmpty = false
        helper.readableDatabase.rawQuery(
            "SELECT 1 FROM station WHERE source = 0 AND (mytag IS NULL OR mytag = '') LIMIT 1",
            null
        ).use { cursor -> hasEmpty = cursor.moveToFirst() }
        if (hasEmpty) tags.add(DEFAULT_TAG)
        return tags
    }

    fun getChannelsByMytag(mytag: String): List<RadioStation> {
        val selection = if (mytag == DEFAULT_TAG) {
            "SELECT * FROM station WHERE (mytag IS NULL OR mytag = '') AND source = 0 ORDER BY name COLLATE NOCASE ASC"
        } else {
            "SELECT * FROM station WHERE mytag = ? AND source = 0 ORDER BY name COLLATE NOCASE ASC"
        }
        val args = if (mytag == DEFAULT_TAG) null else arrayOf(mytag)
        return query(selection, args)
    }

    fun getStationByUuid(uuid: String): RadioStation? {
        helper.readableDatabase.rawQuery("SELECT * FROM station WHERE stationuuid = ?", arrayOf(uuid)).use { cursor ->
            return if (cursor.moveToFirst()) cursorToStation(cursor) else null
        }
    }

    fun getStationsByUuids(uuids: List<String>): List<RadioStation> {
        if (uuids.isEmpty()) return emptyList()
        val found = mutableMapOf<String, RadioStation>()
        uuids.chunked(500).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            query(
                "SELECT * FROM station WHERE stationuuid IN ($placeholders)",
                chunk.toTypedArray()
            ).forEach { found[it.stationuuid] = it }
        }
        return uuids.mapNotNull { found[it] }
    }

    fun saveStation(station: RadioStation): Boolean {
        val values = station.toValues()
        val start = SystemClock.elapsedRealtime()
        return try {
            val db = helper.writableDatabase
            val saved = db.insertWithOnConflict(
                "station", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
            ) != -1L
            if (saved && station.source == 0 &&
                station.mytag.isNotBlank() && station.mytag != DEFAULT_TAG
            ) {
                db.insertWithOnConflict(
                    "radio_category", null,
                    ContentValues().apply {
                        put("name", station.mytag)
                        put("sort", 0)
                    },
                    android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            val elapsed = SystemClock.elapsedRealtime() - start
            if (elapsed > 100) {
                LogUtil.w(
                    TAG,
                    "saveStation slow uuid=${station.stationuuid} fav=${station.isFavorite} " +
                        "elapsed=${elapsed}ms"
                )
            }
            saved
        } catch (e: Exception) {
            LogUtil.e(TAG, "saveStation failed", e)
            false
        }
    }

    fun saveStations(stations: List<RadioStation>): Int {
        val start = SystemClock.elapsedRealtime()
        val existing = mutableMapOf<String, Triple<Int, Int, Int>>()
        try {
            helper.readableDatabase.rawQuery(
                "SELECT stationuuid, isFavorite, playable, fail_count FROM station", null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    existing[cursor.getString(0)] = Triple(
                        cursor.getInt(1),
                        cursor.getInt(2),
                        cursor.getInt(3)
                    )
                }
            }
        } catch (e: Exception) {
            LogUtil.e(TAG, "load existing station state failed", e)
        }
        var saved = 0
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            stations.forEach { station ->
                existing[station.stationuuid]?.let { (favorite, playable, failCount) ->
                    station.isFavorite = favorite
                    if (station.source == 0 && playable == 0) station.playable = 0
                    station.failCount = failCount
                }
                if (saveStation(station)) saved++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        LogUtil.i(
            TAG,
            "saveStations requested=${stations.size} saved=$saved " +
                "elapsed=${SystemClock.elapsedRealtime() - start}ms"
        )
        return saved
    }

    fun setFavorite(uuid: String, favorite: Boolean): Boolean {
        val start = SystemClock.elapsedRealtime()
        val values = ContentValues().apply { put("isFavorite", if (favorite) 1 else 0) }
        val rows = helper.writableDatabase.update("station", values, "stationuuid = ?", arrayOf(uuid))
        LogUtil.i(
            TAG,
            "setFavorite uuid=$uuid favorite=$favorite rows=$rows " +
                "elapsed=${SystemClock.elapsedRealtime() - start}ms"
        )
        return rows > 0
    }

    fun isFavorited(uuid: String): Boolean {
        val start = SystemClock.elapsedRealtime()
        helper.readableDatabase.rawQuery("SELECT isFavorite FROM station WHERE stationuuid = ?", arrayOf(uuid)).use { cursor ->
            val value = cursor.moveToFirst() && cursor.getInt(0) == 1
            LogUtil.i(
                TAG,
                "isFavorited uuid=$uuid -> $value elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
            return value
        }
    }

    fun removeStation(uuid: String) {
        helper.writableDatabase.delete("station", "stationuuid = ?", arrayOf(uuid))
    }

    /**
     * Deletes every internet-radio station in the given category. [DEFAULT_TAG] targets
     * stations without a category. Local audio (source = 1) is never touched.
     */
    fun addRadioCategory(name: String) {
        helper.writableDatabase.insertWithOnConflict(
            "radio_category", null,
            ContentValues().apply {
                put("name", name)
                put("sort", 0)
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun deleteStationsByMytag(mytag: String): Int {
        val db = helper.writableDatabase
        db.beginTransaction()
        return try {
            val selection = if (mytag == DEFAULT_TAG) {
                "(mytag IS NULL OR mytag = '') AND source = 0"
            } else {
                "mytag = ? AND source = 0"
            }
            val args = if (mytag == DEFAULT_TAG) null else arrayOf(mytag)
            val deleted = db.delete("station", selection, args)
            db.delete("radio_category", "name = ?", arrayOf(mytag))
            db.setTransactionSuccessful()
            deleted
        } catch (e: Exception) {
            LogUtil.e(TAG, "deleteStationsByMytag failed", e)
            0
        } finally {
            db.endTransaction()
        }
    }

    fun radioCategoryExists(tag: String): Boolean {
        if (tag == DEFAULT_TAG) {
            helper.readableDatabase.rawQuery(
                "SELECT 1 FROM station WHERE source = 0 AND (mytag IS NULL OR mytag = '') LIMIT 1",
                null
            ).use { cursor -> return cursor.moveToFirst() }
        }
        helper.readableDatabase.rawQuery(
            "SELECT 1 FROM radio_category WHERE name = ? " +
                "UNION ALL SELECT 1 FROM station WHERE source = 0 AND mytag = ? LIMIT 1",
            arrayOf(tag, tag)
        ).use { cursor -> return cursor.moveToFirst() }
    }

    /**
     * Renames a radio category by rewriting the tag on every station that uses it and
     * renaming the category row itself, so empty custom categories can be renamed too.
     * [DEFAULT_TAG] targets stations without a category.
     */
    fun renameRadioCategory(oldTag: String, newTag: String): Boolean {
        val db = helper.writableDatabase
        db.beginTransaction()
        return try {
            val exists = if (oldTag == DEFAULT_TAG) {
                var found = false
                db.rawQuery(
                    "SELECT 1 FROM station WHERE source = 0 AND (mytag IS NULL OR mytag = '') LIMIT 1",
                    null
                ).use { cursor -> found = cursor.moveToFirst() }
                found
            } else {
                var found = false
                db.rawQuery(
                    "SELECT 1 FROM radio_category WHERE name = ? " +
                        "UNION ALL SELECT 1 FROM station WHERE source = 0 AND mytag = ? LIMIT 1",
                    arrayOf(oldTag, oldTag)
                ).use { cursor -> found = cursor.moveToFirst() }
                found
            }
            if (!exists) return false
            val values = ContentValues().apply { put("mytag", newTag) }
            val selection = if (oldTag == DEFAULT_TAG) {
                "source = 0 AND (mytag IS NULL OR mytag = '')"
            } else {
                "source = 0 AND mytag = ?"
            }
            val args = if (oldTag == DEFAULT_TAG) null else arrayOf(oldTag)
            db.update("station", values, selection, args)
            db.insertWithOnConflict(
                "radio_category", null,
                ContentValues().apply {
                    put("name", newTag)
                    put("sort", 0)
                },
                android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
            )
            if (oldTag != DEFAULT_TAG) {
                db.delete("radio_category", "name = ?", arrayOf(oldTag))
            }
            db.setTransactionSuccessful()
            true
        } catch (e: Exception) {
            LogUtil.e(TAG, "renameRadioCategory failed", e)
            false
        } finally {
            db.endTransaction()
        }
    }

    fun setPlayable(uuid: String, playable: Boolean) {
        val values = ContentValues().apply { put("playable", if (playable) 1 else 0) }
        helper.writableDatabase.update("station", values, "stationuuid = ?", arrayOf(uuid))
    }

    fun setFailCount(uuid: String, failCount: Int) {
        val values = ContentValues().apply { put("fail_count", failCount.coerceAtLeast(0)) }
        helper.writableDatabase.update("station", values, "stationuuid = ?", arrayOf(uuid))
    }

    fun isPlayable(uuid: String): Boolean {
        helper.readableDatabase.rawQuery("SELECT playable FROM station WHERE stationuuid = ?", arrayOf(uuid)).use { cursor ->
            return !cursor.moveToFirst() || cursor.getInt(0) == 1
        }
    }

    fun getLocalCategories(): List<String> {
        val result = mutableListOf<String>()
        helper.readableDatabase.rawQuery(
            "SELECT name FROM local_category ORDER BY sort ASC, name COLLATE NOCASE ASC", null
        ).use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.takeIf { it.isNotBlank() }?.let(result::add)
        }
        return result
    }

    fun addLocalCategory(name: String) {
        val values = ContentValues().apply { put("name", name) }
        helper.writableDatabase.insertWithOnConflict(
            "local_category", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    fun localCategoryExists(name: String): Boolean {
        helper.readableDatabase.rawQuery(
            "SELECT 1 FROM local_category WHERE name = ? LIMIT 1", arrayOf(name)
        ).use { cursor -> return cursor.moveToFirst() }
    }

    /**
     * Renames a local audio category and moves every audio source in it to the new name.
     * A blank [oldName] is the virtual default category: renaming it creates the new
     * category row and assigns all uncategorized audio to it.
     */
    fun renameLocalCategory(oldName: String, newName: String): Boolean {
        val db = helper.writableDatabase
        db.beginTransaction()
        return try {
            val renamed = if (oldName.isBlank()) {
                val values = ContentValues().apply {
                    put("name", newName)
                    put("sort", 0)
                }
                db.insertWithOnConflict(
                    "local_category", null, values,
                    android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
                ) != -1L
            } else {
                val values = ContentValues().apply { put("name", newName) }
                db.update("local_category", values, "name = ?", arrayOf(oldName)) > 0
            }
            if (renamed) {
                val stationValues = ContentValues().apply { put("mytag", newName) }
                val selection = if (oldName.isBlank()) {
                    "source = 1 AND (mytag IS NULL OR mytag = '')"
                } else {
                    "source = 1 AND mytag = ?"
                }
                val args = if (oldName.isBlank()) null else arrayOf(oldName)
                db.update("station", stationValues, selection, args)
                db.setTransactionSuccessful()
            }
            renamed
        } catch (e: Exception) {
            LogUtil.e(TAG, "renameLocalCategory failed", e)
            false
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Deletes a local category together with every audio source in it.
     * A blank [name] is the virtual default category, so only its audio is removed.
     */
    fun deleteLocalCategory(name: String): Int {
        val db = helper.writableDatabase
        db.beginTransaction()
        return try {
            val selection = if (name.isBlank()) {
                "source = 1 AND (mytag IS NULL OR mytag = '')"
            } else {
                "source = 1 AND mytag = ?"
            }
            val args = if (name.isBlank()) null else arrayOf(name)
            val deleted = db.delete("station", selection, args)
            if (name.isNotBlank()) {
                db.delete("local_category", "name = ?", arrayOf(name))
            }
            db.setTransactionSuccessful()
            deleted
        } catch (e: Exception) {
            LogUtil.e(TAG, "deleteLocalCategory failed", e)
            0
        } finally {
            db.endTransaction()
        }
    }

    fun getLocalTracks(category: String): List<RadioStation> {
        val selection = if (category.isBlank()) {
            "SELECT * FROM station WHERE source = 1 AND (mytag IS NULL OR mytag = '') ORDER BY name COLLATE NOCASE ASC"
        } else {
            "SELECT * FROM station WHERE source = 1 AND mytag = ? ORDER BY name COLLATE NOCASE ASC"
        }
        val args = if (category.isBlank()) null else arrayOf(category)
        return query(selection, args)
    }

    fun localTrackExists(url: String): Boolean {
        helper.readableDatabase.rawQuery(
            "SELECT 1 FROM station WHERE source = 1 AND url = ? LIMIT 1", arrayOf(url)
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    fun resetLocalPlayable() {
        helper.writableDatabase.execSQL("UPDATE station SET playable = 1 WHERE source = 1")
    }

    fun deleteNasTracks(nasId: String): List<String> {
        val uuids = mutableListOf<String>()
        val like = "nas://$nasId%"
        helper.readableDatabase.rawQuery(
            "SELECT stationuuid FROM station WHERE source = 1 AND url LIKE ?", arrayOf(like)
        ).use { cursor ->
            while (cursor.moveToNext()) uuids.add(cursor.getString(0))
        }
        helper.writableDatabase.delete("station", "source = 1 AND url LIKE ?", arrayOf(like))
        return uuids
    }

    private fun query(sql: String, args: Array<String>? = null): List<RadioStation> {
        val start = SystemClock.elapsedRealtime()
        val result = mutableListOf<RadioStation>()
        try {
            helper.readableDatabase.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) result.add(cursorToStation(cursor))
            }
        } catch (e: Exception) {
            LogUtil.e(TAG, "query failed: $sql", e)
        }
        LogUtil.i(
            TAG,
            "query rows=${result.size} elapsed=${SystemClock.elapsedRealtime() - start}ms " +
                "sql=${sql.replace('\n', ' ').take(90)}"
        )
        return result
    }

    private fun cursorToStation(cursor: Cursor): RadioStation = RadioStation(
        stationuuid = cursor.getStringOrEmpty("stationuuid"),
        name = cursor.getStringOrEmpty("name"),
        url = cursor.getStringOrEmpty("url"),
        urlResolved = cursor.getStringOrEmpty("url_resolved"),
        homepage = cursor.getStringOrEmpty("homepage"),
        favicon = cursor.getStringOrEmpty("favicon"),
        tags = cursor.getStringOrEmpty("tags"),
        country = cursor.getStringOrEmpty("country"),
        countrycode = cursor.getStringOrEmpty("countrycode"),
        state = cursor.getStringOrEmpty("state"),
        language = cursor.getStringOrEmpty("language"),
        languagecodes = cursor.getStringOrEmpty("languagecodes"),
        votes = cursor.getIntOrZero("votes"),
        codec = cursor.getStringOrEmpty("codec"),
        bitrate = cursor.getIntOrZero("bitrate"),
        hls = cursor.getIntOrZero("hls"),
        lastcheckok = cursor.getIntOrZero("lastcheckok"),
        clickcount = cursor.getIntOrZero("clickcount"),
        clicktrend = cursor.getIntOrZero("clicktrend"),
        isFavorite = cursor.getIntOrZero("isFavorite"),
        mytag = cursor.getStringOrEmpty("mytag"),
        playable = cursor.getIntOrDefault("playable", 1),
        source = cursor.getIntOrZero("source"),
        metaParsed = cursor.getIntOrZero("meta_parsed"),
        failCount = cursor.getIntOrZero("fail_count")
    )

    private fun RadioStation.toValues(): ContentValues = ContentValues().apply {
        put("stationuuid", stationuuid)
        put("name", name)
        put("url", url)
        put("url_resolved", urlResolved)
        put("homepage", homepage)
        put("favicon", favicon)
        put("tags", tags)
        put("country", country)
        put("countrycode", countrycode)
        put("state", state)
        put("language", language)
        put("languagecodes", languagecodes)
        put("votes", votes)
        put("codec", codec)
        put("bitrate", bitrate)
        put("hls", hls)
        put("lastcheckok", lastcheckok)
        put("clickcount", clickcount)
        put("clicktrend", clicktrend)
        put("isFavorite", isFavorite)
        put("mytag", mytag)
        put("playable", playable)
        put("source", source)
        put("meta_parsed", metaParsed)
        put("fail_count", failCount)
    }

    private fun Cursor.getStringOrEmpty(column: String): String {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getString(index).orEmpty() else ""
    }

    private fun Cursor.getIntOrZero(column: String): Int = getIntOrDefault(column, 0)

    private fun Cursor.getIntOrDefault(column: String, default: Int): Int {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getInt(index) else default
    }

    companion object {
        private const val TAG = "StationDao"
        const val DEFAULT_TAG = "__default__"
    }
}
