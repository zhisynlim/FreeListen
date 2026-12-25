package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.BookEntity
import com.freelist.database.entity.ChapterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    // ---- 书籍 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBooks(books: List<BookEntity>)

    @Query("SELECT * FROM book ORDER BY title ASC")
    fun observeBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM book WHERE id = :id")
    suspend fun getBookById(id: String): BookEntity?

    @Delete
    suspend fun deleteBook(book: BookEntity)

    @Query("UPDATE book SET groupTag = :groupTag WHERE id = :id")
    suspend fun updateBookGroupTag(id: String, groupTag: String?)

    @Query("UPDATE book SET title = :title WHERE id = :id")
    suspend fun updateBookTitle(id: String, title: String)

    @Query("UPDATE book SET groupTag = NULL WHERE groupTag = :groupTag")
    suspend fun clearBookGroupTag(groupTag: String?)

    // ---- 章节 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("SELECT * FROM chapter WHERE bookId = :bookId ORDER BY sortOrder ASC")
    fun observeChapters(bookId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapter WHERE id = :id")
    suspend fun getChapterById(id: String): ChapterEntity?

    @Query("SELECT * FROM chapter")
    fun observeAllChapters(): Flow<List<ChapterEntity>>

    @Query("UPDATE chapter SET positionMs = :positionMs WHERE id = :id")
    suspend fun updateChapterPosition(id: String, positionMs: Long)

    @Delete
    suspend fun deleteChapter(chapter: ChapterEntity)
}
