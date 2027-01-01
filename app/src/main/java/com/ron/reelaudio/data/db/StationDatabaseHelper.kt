package com.ron.reelaudio.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Looper
import com.ron.reelaudio.util.LogUtil

class StationDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {
    init {
        // Allow list reads to proceed while background tasks persist updates.
        setWriteAheadLoggingEnabled(true)
    }

    override fun getReadableDatabase(): SQLiteDatabase {
        warnIfMainThread("getReadableDatabase")
        return super.getReadableDatabase()
    }

    override fun getWritableDatabase(): SQLiteDatabase {
        warnIfMainThread("getWritableDatabase")
        return super.getWritableDatabase()
    }

    private fun warnIfMainThread(operation: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            LogUtil.w(TAG, "$operation called on main thread")
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(CREATE_STATION)
        db.execSQL(CREATE_LOCAL_CATEGORY)
        db.execSQL(CREATE_RADIO_CATEGORY)
        db.execSQL("CREATE INDEX idx_station_favorite ON station(isFavorite)")
        db.execSQL("CREATE INDEX idx_station_source ON station(source)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE station ADD COLUMN fail_count INTEGER DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL(CREATE_RADIO_CATEGORY)
            db.execSQL(
                "INSERT OR IGNORE INTO radio_category(name) " +
                    "SELECT DISTINCT mytag FROM station " +
                    "WHERE source = 0 AND mytag IS NOT NULL AND mytag != ''"
            )
        }
    }

    companion object {
        private const val TAG = "StationDatabaseHelper"
        const val DATABASE_NAME = "radio_stations.db"
        const val DATABASE_VERSION = 3

        const val CREATE_STATION = """
            CREATE TABLE IF NOT EXISTS station (
                stationuuid TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                url TEXT,
                url_resolved TEXT,
                homepage TEXT,
                favicon TEXT,
                tags TEXT,
                country TEXT,
                countrycode TEXT,
                state TEXT,
                language TEXT,
                languagecodes TEXT,
                votes INTEGER DEFAULT 0,
                codec TEXT,
                bitrate INTEGER DEFAULT 0,
                hls INTEGER DEFAULT 0,
                lastcheckok INTEGER DEFAULT 0,
                clickcount INTEGER DEFAULT 0,
                clicktrend INTEGER DEFAULT 0,
                isFavorite INTEGER DEFAULT 0,
                mytag TEXT DEFAULT '',
                playable INTEGER DEFAULT 1,
                source INTEGER DEFAULT 0,
                meta_parsed INTEGER DEFAULT 0,
                fail_count INTEGER DEFAULT 0
            )
        """

        const val CREATE_LOCAL_CATEGORY = """
            CREATE TABLE IF NOT EXISTS local_category (
                name TEXT PRIMARY KEY,
                sort INTEGER DEFAULT 0
            )
        """

        const val CREATE_RADIO_CATEGORY = """
            CREATE TABLE IF NOT EXISTS radio_category (
                name TEXT PRIMARY KEY,
                sort INTEGER DEFAULT 0
            )
        """
    }
}
