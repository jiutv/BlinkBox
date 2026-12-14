package com.github.tvbox.osc.data

import android.annotation.SuppressLint
import android.database.Cursor
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.util.FileUtils
import java.io.File
import java.io.IOException

class AppDataManager private constructor() {
    companion object {
        private const val DB_FILE_VERSION = 3
        private const val DB_NAME = "tvbox"

        @Volatile
        private var manager: AppDataManager? = null
        private var dbInstance: AppDataBase? = null

        @JvmStatic
        fun init() {
            if (manager == null) {
                synchronized(AppDataManager::class.java) {
                    if (manager == null) manager = AppDataManager()
                }
            }
        }

        private val MIGRATION_1_2 = Migration(1, 2) { db ->
            try { db.execSQL("ALTER TABLE sourceState ADD COLUMN tidSort TEXT") } catch (e: SQLiteException) { e.printStackTrace() }
        }

        @SuppressLint("Range")
        private val MIGRATION_2_3 = Migration(2, 3) { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `vodRecordTmp` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vodId` TEXT, `updateTime` INTEGER NOT NULL, `sourceKey` TEXT, `data` BLOB, `dataJson` TEXT, `testMigration` INTEGER NOT NULL)")
            val cursor: Cursor = db.query("SELECT * FROM vodRecord")
            while (cursor.moveToNext()) {
                val id = cursor.getInt(cursor.getColumnIndex("id"))
                val vodId = cursor.getInt(cursor.getColumnIndex("vodId"))
                val updateTime = cursor.getLong(cursor.getColumnIndex("updateTime"))
                val sourceKey = cursor.getString(cursor.getColumnIndex("sourceKey"))
                val dataJson = cursor.getString(cursor.getColumnIndex("dataJson"))
                db.execSQL(
                    "INSERT INTO vodRecordTmp (id, vodId, updateTime, sourceKey, dataJson, testMigration) VALUES" +
                        " ('$id', '$vodId', '$updateTime', '$sourceKey', '$dataJson',0  )"
                )
            }
            db.execSQL("DROP TABLE vodRecord")
            db.execSQL("ALTER TABLE vodRecordTmp RENAME TO vodRecord")
        }

        private val MIGRATION_3_4 = Migration(3, 4) { db ->
            try { db.execSQL("ALTER TABLE vodRecord ADD COLUMN dataJson TEXT") } catch (e: SQLiteException) { e.printStackTrace() }
        }

        private val MIGRATION_4_5 = Migration(4, 5) { db ->
            try { db.execSQL("ALTER TABLE localSource ADD COLUMN type INTEGER NOT NULL DEFAULT 0") } catch (e: SQLiteException) { e.printStackTrace() }
        }

        private fun dbPath(): String = DB_NAME + ".v" + DB_FILE_VERSION + ".db"

        @JvmStatic
        fun get(): AppDataBase {
            if (manager == null) throw RuntimeException("AppDataManager is no init")
            if (dbInstance == null) {
                dbInstance = Room.databaseBuilder(App.getInstance(), AppDataBase::class.java, dbPath())
                    .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) { super.onCreate(db) }
                        override fun onOpen(db: SupportSQLiteDatabase) { super.onOpen(db) }
                    })
                    .allowMainThreadQueries()
                    .build()
            }
            return dbInstance!!
        }

        @JvmStatic
        @Throws(IOException::class)
        fun backup(path: File): Boolean {
            if (dbInstance != null && dbInstance!!.isOpen) dbInstance!!.close()
            val db = App.getInstance().getDatabasePath(dbPath())
            return if (db.exists()) {
                FileUtils.copyFile(db, path)
                true
            } else false
        }

        @JvmStatic
        @Throws(IOException::class)
        fun restore(path: File): Boolean {
            if (dbInstance != null && dbInstance!!.isOpen) dbInstance!!.close()
            val db = App.getInstance().getDatabasePath(dbPath())
            if (db.exists()) db.delete()
            if (db.parentFile != null && !db.parentFile.exists()) db.parentFile.mkdirs()
            FileUtils.copyFile(path, db)
            return true
        }
    }
}
