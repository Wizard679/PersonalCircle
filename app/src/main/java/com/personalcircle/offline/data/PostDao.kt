package com.personalcircle.offline.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface PostDao {
    @Insert
    suspend fun insertPost(post: PostEntity): Long

    @Insert
    suspend fun insertMedia(items: List<MediaEntity>)

    @Insert
    suspend fun insertComment(comment: CommentEntity): Long

    @Update
    suspend fun updatePost(post: PostEntity)

    @Query("SELECT * FROM posts WHERE id = :postId LIMIT 1")
    suspend fun getPost(postId: Long): PostEntity?

    @Transaction
    @Query("SELECT * FROM posts WHERE id = :postId LIMIT 1")
    suspend fun getPostWithContent(postId: Long): PostWithContent?

    @Transaction
    @Query("SELECT * FROM posts ORDER BY pinned DESC, createdAt DESC")
    suspend fun getAllPosts(): List<PostWithContent>

    @Query("SELECT fileName FROM media")
    suspend fun getAllMediaFileNames(): List<String>

    @Query("DELETE FROM comments WHERE id = :commentId")
    suspend fun deleteComment(commentId: Long)

    @Query("DELETE FROM posts WHERE id = :postId")
    suspend fun deletePost(postId: Long)

    @Query("DELETE FROM posts")
    suspend fun clearPosts()

    @Query("""
        SELECT DISTINCT p.* FROM posts p
        LEFT JOIN media m ON m.postId = p.id
        LEFT JOIN comments c ON c.postId = p.id
        WHERE (
            :pattern IS NULL OR
            p.text LIKE :pattern ESCAPE '\' OR
            p.linkUrl LIKE :pattern ESCAPE '\' OR
            p.linkTitle LIKE :pattern ESCAPE '\' OR
            p.location LIKE :pattern ESCAPE '\' OR
            m.originalName LIKE :pattern ESCAPE '\' OR
            m.mimeType LIKE :pattern ESCAPE '\' OR
            c.text LIKE :pattern ESCAPE '\'
        )
        AND p.createdAt >= :startAt AND p.createdAt <= :endAt
        AND (:favoritesOnly = 0 OR p.favorite = 1)
        AND (
            :kind = 'ALL' OR
            (:kind = 'TEXT' AND NOT EXISTS(SELECT 1 FROM media tm WHERE tm.postId = p.id) AND p.linkUrl = '') OR
            (:kind = 'LINK' AND p.linkUrl != '') OR
            (:kind = 'IMAGE' AND EXISTS(SELECT 1 FROM media im WHERE im.postId = p.id AND im.kind = 'IMAGE')) OR
            (:kind = 'VIDEO' AND EXISTS(SELECT 1 FROM media vm WHERE vm.postId = p.id AND vm.kind = 'VIDEO')) OR
            (:kind = 'AUDIO' AND EXISTS(SELECT 1 FROM media am WHERE am.postId = p.id AND am.kind = 'AUDIO')) OR
            (:kind = 'FILE' AND EXISTS(SELECT 1 FROM media fm WHERE fm.postId = p.id AND fm.kind = 'FILE'))
        )
        ORDER BY p.pinned DESC, p.createdAt DESC
    """)
    suspend fun searchPosts(
        pattern: String?,
        kind: String,
        favoritesOnly: Boolean,
        startAt: Long,
        endAt: Long
    ): List<PostEntity>
}
