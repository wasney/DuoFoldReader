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
import com.duofold.reader.model.BookFormat
import com.duofold.reader.model.BookSource
import com.duofold.reader.model.LibraryBook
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

    @Query("DELETE FROM library_books WHERE id = :id")
    suspend fun deleteBook(id: String)
}

@Database(entities = [LibraryBook::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "duofold_reader.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
