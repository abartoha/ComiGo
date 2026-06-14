package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "comic_books")
data class ComicBook(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uriString: String,      // URI of the document/file from SAF
    val name: String,           // Name of the file/book
    val size: Long = 0,         // File size
    val totalPages: Int = 0,    // Page count
    val currentPage: Int = 0,   // Active reading page index (0-based)
    val lastReadTime: Long = 0, // Timestamp for "recently read" sorting
    val coverPath: String? = null, // Extracted cover page file path in cache
    val tags: String = "",         // Comma separated tag groups
    val isCompleted: Boolean = false, // Quick completion status flag
    val isFavorite: Boolean = false  // Quick favorite selection flag
)

data class ScanReport(
    val directoryUri: String,
    val directoryName: String,
    val totalEntitiesFound: Int,
    val totalComicsMatched: Int,
    val newlyImportedCount: Int,
    val alreadyExistingCount: Int,
    val newlyImportedNames: List<String>,
    val failedImports: List<String>
)
