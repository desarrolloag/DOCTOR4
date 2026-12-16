package com.agelectronica.doctor4assistant.data.local.db

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.requery.android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatalogDatabaseHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dbName = "catalog_prebuilt.db"
    private val assetPath = "knowledge/catalog_prebuilt.db"
    private var cachedDb: SQLiteDatabase? = null

    @Synchronized
    fun getReadableDatabase(): SQLiteDatabase {
        cachedDb?.let {
            if (it.isOpen) return it
        }
        val dbFile = ensureDatabaseCopied()
        val db = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        cachedDb = db
        return db
    }

    private fun ensureDatabaseCopied(): File {
        val targetFile = context.getDatabasePath(dbName)
        targetFile.parentFile?.mkdirs()

        val assetSize = context.assets.openFd(assetPath).use { it.length }
        if (targetFile.exists() && targetFile.length() == assetSize) {
            return targetFile
        }

        context.assets.open(assetPath).use { input ->
            FileOutputStream(targetFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        return targetFile
    }

    fun getRecordCount(): Int {
        return runCatching {
            val db = getReadableDatabase()
            db.rawQuery("SELECT COUNT(*) FROM products", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
        }.getOrDefault(0)
    }
}
