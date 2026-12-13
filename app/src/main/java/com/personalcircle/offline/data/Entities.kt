package com.personalcircle.offline.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "posts",
    indices = [Index("createdAt"), Index("favorite"), Index("pinned")]
)
data class PostEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val location: String = "",
    val linkUrl: String = "",
    val linkTitle: String = "",
    val sourcePackage: String = "",
    val liked: Boolean = false,
    val favorite: Boolean = false,
    val pinned: Boolean = false
)

@Entity(
    tableName = "media",
    foreignKeys = [ForeignKey(
        entity = PostEntity::class,
        parentColumns = ["id"],
        childColumns = ["postId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("postId")]
)
data class MediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val postId: Long = 0,
    val fileName: String = "",
    val originalName: String = "",
    val mimeType: String = "application/octet-stream",
    val kind: String = "FILE",
    val sortOrder: Int = 0,
    val sizeBytes: Long = 0
)

@Entity(
    tableName = "comments",
    foreignKeys = [ForeignKey(
        entity = PostEntity::class,
        parentColumns = ["id"],
        childColumns = ["postId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("postId")]
)
data class CommentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val postId: Long = 0,
    val text: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class PostWithContent(
    @Embedded val post: PostEntity,
    @Relation(parentColumn = "id", entityColumn = "postId")
    val media: List<MediaEntity> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "postId")
    val comments: List<CommentEntity> = emptyList()
)

enum class ImportMode { MERGE, REPLACE }

data class SearchFilter(
    val query: String = "",
    val kind: String = "ALL",
    val favoritesOnly: Boolean = false,
    val startAt: Long = 0,
    val endAt: Long = Long.MAX_VALUE
)
