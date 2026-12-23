package com.duofold.reader.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.duofold.reader.model.BookFormat
import com.duofold.reader.model.BookSource
import com.duofold.reader.model.LibraryBook
import com.duofold.reader.model.ReadingDirection
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter
    fun fromFormat(value: BookFormat): String = value.name

    @TypeConverter
    fun toFormat(value: String): BookFormat = BookFormat.valueOf(value)

    @TypeConverter
    fun fromSource(value: BookSource): String = value.name

    @TypeConverter
    fun toSource(value: String): BookSource = BookSource.valueOf(value)

    @TypeConverter
    fun fromReadingDirection(value: ReadingDirection): String = value.name

    @TypeConverter
    fun toReadingDirection(value: String): ReadingDirection =
        runCatching { ReadingDirection.valueOf(value) }.getOrDefault(ReadingDirection.LEFT_TO_RIGHT)
}

@Dao
interface BookDao {
    @Query("SELECT * FROM library_books ORDER BY lastOpenedAt DESC")
    fun observeAllBooks(): Flow<List<LibraryBook>>

    @Query("SELECT * FROM library_books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: String): LibraryBook?

    @Query("SELECT * FROM library_books WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getBookByRemoteId(remoteId: String): LibraryBook?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: LibraryBook)

    @Query("UPDATE library_books SET currentPage = :page, totalPages = :totalPages, lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateProgress(id: String, page: Int, totalPages: Int, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE library_books SET readingDirection = :direction WHERE id = :id")
    suspend fun updateReadingDirection(id: String, direction: ReadingDirection)

    @Query("DELETE FROM library_books WHERE id = :id")
    suspend fun deleteBook(id: String)
}

@Database(entities = [LibraryBook::class], version = 2, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE library_books ADD COLUMN readingDirection TEXT NOT NULL DEFAULT 'LEFT_TO_RIGHT'"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "duofold_reader.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
