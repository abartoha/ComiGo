package com.example.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ComicBookDao {
    @Query("SELECT * FROM comic_books ORDER BY lastReadTime DESC")
    fun getAllComicsFlow(): Flow<List<ComicBook>>

    @Query("SELECT * FROM comic_books ORDER BY lastReadTime DESC")
    suspend fun getAllComics(): List<ComicBook>

    @Query("SELECT * FROM comic_books WHERE uriString = :uri limit 1")
    suspend fun getComicByUri(uri: String): ComicBook?

    @Query("SELECT * FROM comic_books WHERE id = :id limit 1")
    suspend fun getComicById(id: Long): ComicBook?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComic(comic: ComicBook): Long

    @Update
    suspend fun updateComic(comic: ComicBook)

    @Delete
    suspend fun deleteComic(comic: ComicBook)

    @Query("DELETE FROM comic_books WHERE uriString = :uriString")
    suspend fun deleteComicByUri(uriString: String)
}

@Database(entities = [ComicBook::class], version = 2, exportSchema = false)
abstract class ComicDatabase : RoomDatabase() {
    abstract val dao: ComicBookDao

    companion object {
        @Volatile
        private var INSTANCE: ComicDatabase? = null

        fun getDatabase(context: Context): ComicDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ComicDatabase::class.java,
                    "comic_reader.db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
