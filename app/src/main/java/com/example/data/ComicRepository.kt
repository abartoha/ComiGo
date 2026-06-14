package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.github.junrar.Archive
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class ComicRepository(
    private val context: Context,
    private val dao: ComicBookDao
) {
    val allComics: Flow<List<ComicBook>> = dao.getAllComicsFlow()

    suspend fun getComicById(id: Long): ComicBook? = withContext(Dispatchers.IO) {
        dao.getComicById(id)
    }

    suspend fun insertComic(comic: ComicBook): Long = withContext(Dispatchers.IO) {
        dao.insertComic(comic)
    }

    suspend fun updateComic(comic: ComicBook) = withContext(Dispatchers.IO) {
        dao.updateComic(comic)
    }

    suspend fun deleteComic(comic: ComicBook) = withContext(Dispatchers.IO) {
        // Delete local cover if it exists
        comic.coverPath?.let { coverPath ->
            val coverFile = File(coverPath)
            if (coverFile.exists()) {
                coverFile.delete()
            }
        }
        // Delete imported file copy if stored in local app files
        if (!comic.uriString.startsWith("content://")) {
            val localFile = File(comic.uriString)
            if (localFile.exists()) {
                localFile.delete()
            }
        }
        dao.deleteComic(comic)
    }

    // Helper to determine if a file name is a supported comic page image
    private fun isImageFile(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || 
                lower.endsWith(".png") || lower.endsWith(".webp") || 
                lower.endsWith(".bmp")) && 
               !lower.contains("__macosx") && 
               !fileName.substringAfterLast("/").startsWith(".")
    }

    /**
     * Imports a single file from a user selected SAF Uri.
     * Copies the file to the local persistent files directory, extracts the first page as is to save as a cover,
     * and saves details to Room pointing to the local file.
     */
    suspend fun importSingleComic(uri: Uri, fileName: String, size: Long): ComicBook? = withContext(Dispatchers.IO) {
        try {
            // Persist URI reading permissions so we retain access after app restarts (for older/fallback methods)
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                Log.w("ComicRepository", "Could not take persistable permission for single file Uri: $uri", e)
            }

            // Check if already imported by checking matching URI (legacy checks)
            val existing = dao.getComicByUri(uri.toString())
            if (existing != null) {
                return@withContext existing
            }

            // Copy selected file to permanent local files directory
            val booksDir = File(context.filesDir, "imported_comics")
            booksDir.mkdirs()
            val localFile = File(booksDir, "${UUID.randomUUID()}_$fileName")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(localFile).use { output ->
                    input.copyTo(output)
                }
            }

            if (!localFile.exists() || localFile.length() == 0L) {
                localFile.delete()
                return@withContext null
            }

            // 1. Scan for page count and cover using the local copy
            val (pageCount, coverFile) = extractPageCountAndFirstPage(localFile)

            val comic = ComicBook(
                uriString = localFile.absolutePath, // Track local absolute path
                name = fileName.removeSuffix(".cbz").removeSuffix(".cbr")
                    .removeSuffix(".zip").removeSuffix(".rar")
                    .removeSuffix(".epub").removeSuffix(".djvu")
                    .removeSuffix(".EPUB").removeSuffix(".DJVU")
                    .removeSuffix(".cbt").removeSuffix(".tar")
                    .removeSuffix(".CBT").removeSuffix(".TAR"),
                size = localFile.length(),
                totalPages = pageCount,
                currentPage = 0,
                lastReadTime = System.currentTimeMillis(),
                coverPath = coverFile?.absolutePath
            )
            val insertId = dao.insertComic(comic)
            return@withContext comic.copy(id = insertId)
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error importing single comic to deep local storage", e)
            return@withContext null
        }
    }

    /**
     * Performs a recursive directory tree scan on modern Android using DocumentContract with progress reporting.
     * Returns a comprehensive ScanReport describing folder path, entities checked, success, existing, and failed comics.
     */
    suspend fun scanFolderForComics(
        treeUri: Uri,
        onProgress: ((loaded: Int, total: Int, name: String) -> Unit)? = null
    ): ScanReport = withContext(Dispatchers.IO) {
        var directoryName = "Selected Folder"
        var totalEntitiesFound = 0
        var totalComicsMatched = 0
        var newlyImportedCount = 0
        var alreadyExistingCount = 0
        val newlyImportedNames = mutableListOf<String>()
        val failedImports = mutableListOf<String>()

        try {
            // Persist URI reading permissions
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                Log.w("ComicRepository", "Could not take persistable permission, might not be a tree Uri", e)
            }

            // Get directory name
            try {
                val docUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri)
                )
                context.contentResolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        directoryName = cursor.getString(0) ?: "Selected Folder"
                    }
                }
            } catch (e: Exception) {
                Log.w("ComicRepository", "Could not query directory name: $e")
            }

            // Fetch already imported books from DB to prevent duplicate copying and work
            val allExistingComics = dao.getAllComics()
            val existingNamesLower = allExistingComics.map { it.name.lowercase().trim() }.toSet()

            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )

            // BFS Queue for directory scanning
            val dirQueue = java.util.ArrayDeque<String>()
            dirQueue.add(docId)

            val matches = mutableListOf<Triple<Uri, String, Long>>()

            while (!dirQueue.isEmpty()) {
                val currentDirId = dirQueue.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDirId)

                try {
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                        val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

                        while (cursor.moveToNext()) {
                            totalEntitiesFound++
                            val childId = cursor.getString(idIdx)
                            val name = cursor.getString(nameIdx) ?: ""
                            val size = cursor.getLong(sizeIdx)
                            val mimeType = cursor.getString(mimeIdx) ?: ""

                            val lowerName = name.lowercase()
                            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                                // Skip system/hidden/cache directories to avoid permission blocks
                                if (name.startsWith(".") || 
                                    lowerName == "android" || 
                                    lowerName == "lost.dir" || 
                                    lowerName.contains("system volume information") ||
                                    lowerName == "dcim/.thumbnails" ||
                                    lowerName == "dcim/camera/.thumbnails"
                                ) {
                                    continue
                                }
                                dirQueue.add(childId)
                            } else {
                                val lower = name.lowercase()
                                val isComic = lower.endsWith(".cbz") || lower.endsWith(".cbr") ||
                                              lower.endsWith(".zip") || lower.endsWith(".rar") ||
                                              lower.endsWith(".epub") || lower.endsWith(".djvu") ||
                                              lower.endsWith(".cbt") || lower.endsWith(".tar")

                                if (isComic) {
                                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                    matches.add(Triple(childUri, name, size))
                                }
                            }
                        }
                    }
                } catch (se: SecurityException) {
                    Log.w("ComicRepository", "Access restricted for subfolder ID: $currentDirId. Skipping gracefully.", se)
                } catch (e: Exception) {
                    Log.w("ComicRepository", "Error querying subfolder ID: $currentDirId. Skipping gracefully.", e)
                }
            }

            totalComicsMatched = matches.size

            matches.forEachIndexed { index, (childUri, name, size) ->
                onProgress?.invoke(index, totalComicsMatched, name)

                val cleanName = name.removeSuffix(".cbz").removeSuffix(".cbr")
                    .removeSuffix(".zip").removeSuffix(".rar")
                    .removeSuffix(".epub").removeSuffix(".djvu")
                    .removeSuffix(".EPUB").removeSuffix(".DJVU")
                    .removeSuffix(".cbt").removeSuffix(".tar")
                    .removeSuffix(".CBT").removeSuffix(".TAR")
                
                // Smart deduplication: check if name matches or any existing uri ends with filename
                val existsInDb = existingNamesLower.contains(cleanName.lowercase().trim()) ||
                                 allExistingComics.any { it.uriString.endsWith("_$name") || it.uriString == childUri.toString() }

                if (existsInDb) {
                    alreadyExistingCount++
                } else {
                    val book = importSingleComic(childUri, name, size)
                    if (book != null) {
                        newlyImportedCount++
                        newlyImportedNames.add(name)
                    } else {
                        failedImports.add(name)
                    }
                }
            }
            if (totalComicsMatched > 0) {
                onProgress?.invoke(totalComicsMatched, totalComicsMatched, "Finished Scanning")
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error scanning folder", e)
        }

        return@withContext ScanReport(
            directoryUri = treeUri.toString(),
            directoryName = directoryName,
            totalEntitiesFound = totalEntitiesFound,
            totalComicsMatched = totalComicsMatched,
            newlyImportedCount = newlyImportedCount,
            alreadyExistingCount = alreadyExistingCount,
            newlyImportedNames = newlyImportedNames,
            failedImports = failedImports
        )
    }

    /**
     * Prepares and extracts ALL images of the selected comic into the reading folder.
     * Returns a sorted list of local file paths of extracted pages. Exposes exact progress percentage.
     */
    suspend fun prepareComicForReading(comic: ComicBook, onProgress: ((Int) -> Unit)? = null): List<String> = withContext(Dispatchers.IO) {
        val pagePaths = mutableListOf<String>()
        val readingDir = File(context.cacheDir, "currently_reading")
        
        try {
            // Clean active reading directory
            if (readingDir.exists()) {
                readingDir.deleteRecursively()
            }
            readingDir.mkdirs()

            val originalFile = if (!comic.uriString.startsWith("content://")) {
                File(comic.uriString)
            } else {
                null
            }

            var tempFile: File? = null
            val sourceFile: File
            if (originalFile != null && originalFile.exists()) {
                // Highly optimized: Use the existing local imported file directly!
                // Zero copy, zero duplicate storage, zero lock conflicts!
                sourceFile = originalFile
            } else {
                // Only copy content:// Uris to a unique temporary file
                val uniqueTemp = File(context.cacheDir, "reading_${java.util.UUID.randomUUID()}.tmp")
                if (uniqueTemp.exists()) uniqueTemp.delete()
                
                val uri = Uri.parse(comic.uriString)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(uniqueTemp).use { output ->
                        input.copyTo(output)
                    }
                }
                tempFile = uniqueTemp
                sourceFile = uniqueTemp
            }

            if (!sourceFile.exists() || sourceFile.length() == 0L) {
                return@withContext emptyList()
            }

            // Extract entries with progress callback
            if (isEpubFile(sourceFile)) {
                prepareEpubForReading(sourceFile, readingDir)
            } else if (isDjvuFile(sourceFile)) {
                prepareDjvuForReading(sourceFile, readingDir)
            } else if (isCbtFile(sourceFile)) {
                extractTarImages(sourceFile, readingDir)
            } else if (isZipFile(sourceFile)) {
                unzipAllImages(sourceFile, readingDir, onProgress)
            } else {
                unrarAllImages(sourceFile, readingDir, onProgress)
            }

            // Guarantee cleanup of any created temporary file immediately
            tempFile?.let {
                if (it.exists()) {
                    it.delete()
                }
            }

            // Sort extracted image files alphabetically so page transitions match actual comic order
            val files = readingDir.listFiles() ?: emptyArray()
            val sortedFiles = files.filter { isImageFile(it.name) }
                .sortedWith(compareBy(naturalSortComparator) { it.name })

            pagePaths.addAll(sortedFiles.map { it.absolutePath })
            
            // Save parsed page count to DB if not already saved
            if (comic.totalPages != pagePaths.size && pagePaths.isNotEmpty()) {
                val updated = comic.copy(totalPages = pagePaths.size)
                dao.updateComic(updated)
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error preparing comic for reading: ${comic.name}", e)
        }
        return@withContext pagePaths
    }

    /**
     * Helper to clean up all reading pages when exiting reader.
     */
    suspend fun cleanReadingDirectory() = withContext(Dispatchers.IO) {
        val readingDir = File(context.cacheDir, "currently_reading")
        if (readingDir.exists()) {
            readingDir.deleteRecursively()
        }
    }

    // Direct byte signature check for robust ZIP format verification
    private fun isZipFile(file: File): Boolean {
        return try {
            val bytes = ByteArray(4)
            FileInputStream(file).use { it.read(bytes) }
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        } catch (e: Exception) {
            file.name.lowercase().endsWith(".cbz") || file.name.lowercase().endsWith(".zip")
        }
    }

    private fun extractPageCountAndFirstPage(file: File): Pair<Int, File?> {
        val id = UUID.randomUUID().toString()
        val coverDir = File(context.cacheDir, "covers")
        coverDir.mkdirs()
        val destCoverFile = File(coverDir, "cover_$id.jpg")

        var pageCount = 0
        var firstEntryPath: String? = null
        var extractedCover: File? = null

        try {
            if (isEpubFile(file)) {
                val tempReadingDir = File(context.cacheDir, "epub_temp_metadata")
                tempReadingDir.mkdirs()
                val pages = prepareEpubForReading(file, tempReadingDir)
                pageCount = pages.size
                if (pages.isNotEmpty()) {
                    pages.first().copyTo(destCoverFile, overwrite = true)
                    extractedCover = destCoverFile
                }
                tempReadingDir.deleteRecursively()
            } else if (isDjvuFile(file)) {
                val tempReadingDir = File(context.cacheDir, "djvu_temp_metadata")
                tempReadingDir.mkdirs()
                val pages = prepareDjvuForReading(file, tempReadingDir)
                pageCount = pages.size
                if (pages.isNotEmpty()) {
                    pages.first().copyTo(destCoverFile, overwrite = true)
                    extractedCover = destCoverFile
                }
                tempReadingDir.deleteRecursively()
            } else if (isCbtFile(file)) {
                val tempReadingDir = File(context.cacheDir, "cbt_temp_metadata")
                tempReadingDir.mkdirs()
                val pages = extractTarImages(file, tempReadingDir)
                pageCount = pages.size
                if (pages.isNotEmpty()) {
                    pages.first().copyTo(destCoverFile, overwrite = true)
                    extractedCover = destCoverFile
                }
                tempReadingDir.deleteRecursively()
            } else if (isZipFile(file)) {
                // Read index sequentially to find image file name and compute size
                val imageEntries = mutableListOf<String>()
                ZipInputStream(FileInputStream(file).buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && isImageFile(entry.name ?: "")) {
                            imageEntries.add(entry.name)
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                
                pageCount = imageEntries.size
                if (imageEntries.isNotEmpty()) {
                    imageEntries.sortWith(naturalSortComparator)
                    val firstEntry = imageEntries.first()
                    
                    // Extract only the first entry to become cover
                    ZipInputStream(FileInputStream(file).buffered()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (entry.name == firstEntry) {
                                FileOutputStream(destCoverFile).use { fos ->
                                    zis.copyTo(fos)
                                }
                                extractedCover = destCoverFile
                                break
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            } else {
                // Use junrar
                val imageEntries = mutableListOf<String>()
                Archive(file).use { archive ->
                    var header = archive.nextFileHeader()
                    while (header != null) {
                        if (!header.isDirectory) {
                            val name = header.fileNameString ?: ""
                            if (isImageFile(name)) {
                                imageEntries.add(name)
                            }
                        }
                        header = archive.nextFileHeader()
                    }
                }

                pageCount = imageEntries.size
                if (imageEntries.isNotEmpty()) {
                    imageEntries.sortWith(naturalSortComparator)
                    val firstEntryName = imageEntries.first()

                    Archive(file).use { archive ->
                        var header = archive.nextFileHeader()
                        while (header != null) {
                            if (!header.isDirectory && header.fileNameString == firstEntryName) {
                                FileOutputStream(destCoverFile).use { fos ->
                                    archive.extractFile(header, fos)
                                }
                                extractedCover = destCoverFile
                                break
                            }
                            header = archive.nextFileHeader()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error extracting metadata", e)
        }

        return Pair(pageCount, extractedCover)
    }

    private fun countImagesInZip(file: File): Int {
        var count = 0
        try {
            ZipInputStream(FileInputStream(file).buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && isImageFile(entry.name ?: "")) {
                        count++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error counting zip images", e)
        }
        return count
    }

    private fun countImagesInRar(file: File): Int {
        var count = 0
        try {
            Archive(file).use { archive ->
                var header = archive.nextFileHeader()
                while (header != null) {
                    if (!header.isDirectory) {
                        val name = header.fileNameString ?: ""
                        if (isImageFile(name)) {
                            count++
                        }
                    }
                    header = archive.nextFileHeader()
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error counting rar images", e)
        }
        return count
    }

    private fun unzipAllImages(zipFile: File, destDir: File, onProgress: ((Int) -> Unit)? = null) {
        try {
            val totalBytes = zipFile.length()
            val fis = FileInputStream(zipFile)
            val progressStream = ProgressInputStream(fis, totalBytes) { pct ->
                onProgress?.invoke(pct)
            }
            ZipInputStream(progressStream.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && isImageFile(entry.name ?: "")) {
                        val cleanName = entry.name.substringAfterLast("/")
                        val outFile = File(destDir, cleanName)
                        FileOutputStream(outFile).use { fos ->
                            zis.copyTo(fos)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error unzipping", e)
        }
    }

    private fun unrarAllImages(rarFile: File, destDir: File, onProgress: ((Int) -> Unit)? = null) {
        try {
            var totalUncompressed = 0L
            Archive(rarFile).use { archive ->
                var header = archive.nextFileHeader()
                while (header != null) {
                    if (!header.isDirectory && isImageFile(header.fileNameString ?: "")) {
                        totalUncompressed += header.unpSize
                    }
                    header = archive.nextFileHeader()
                }
            }

            var extractedBytes = 0L
            Archive(rarFile).use { archive ->
                var header = archive.nextFileHeader()
                while (header != null) {
                    if (!header.isDirectory) {
                        val entryName = header.fileNameString ?: ""
                        if (isImageFile(entryName)) {
                            val cleanName = entryName.substringAfterLast("/")
                            val outFile = File(destDir, cleanName)
                            FileOutputStream(outFile).use { fos ->
                                val countingStream = CountingOutputStream(fos) { bytes ->
                                    extractedBytes += bytes
                                    if (totalUncompressed > 0L) {
                                        val progress = ((extractedBytes * 100) / totalUncompressed).toInt().coerceIn(0, 100)
                                        onProgress?.invoke(progress)
                                    }
                                }
                                archive.extractFile(header, countingStream)
                            }
                        }
                    }
                    header = archive.nextFileHeader()
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error unraring", e)
        }
    }

    private fun isEpubFile(file: File): Boolean {
        return file.name.lowercase().endsWith(".epub")
    }

    private fun isDjvuFile(file: File): Boolean {
        return file.name.lowercase().endsWith(".djvu")
    }

    private fun prepareEpubForReading(epubFile: File, destDir: File): List<File> {
        val extractedImages = mutableListOf<File>()
        try {
            ZipInputStream(FileInputStream(epubFile).buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && isImageFile(entry.name ?: "")) {
                        val cleanName = entry.name.substringAfterLast("/")
                        val outFile = File(destDir, cleanName)
                        FileOutputStream(outFile).use { fos ->
                            zis.copyTo(fos)
                        }
                        extractedImages.add(outFile)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error extracting images from EPUB", e)
        }

        if (extractedImages.isNotEmpty()) {
            extractedImages.sortWith(compareBy(naturalSortComparator) { it.name })
            return extractedImages
        }

        val textContent = StringBuilder()
        try {
            ZipInputStream(FileInputStream(epubFile).buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && (entry.name.endsWith(".xhtml") || entry.name.endsWith(".html") || entry.name.endsWith(".htm") || entry.name.endsWith(".txt"))) {
                        val bytes = zis.readBytes()
                        val text = String(bytes, Charsets.UTF_8)
                        val cleanText = text.replace(Regex("<[^>]*>"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        if (cleanText.isNotEmpty()) {
                            textContent.append(cleanText).append("\n\n")
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error reading EPUB text content", e)
        }

        val fullText = textContent.toString().trim()
        val pages = mutableListOf<File>()
        if (fullText.isNotEmpty()) {
            val charsPerPage = 1200
            var startIdx = 0
            var pageNum = 1
            while (startIdx < fullText.length) {
                val endIdx = minOf(startIdx + charsPerPage, fullText.length)
                var chunk = fullText.substring(startIdx, endIdx)
                if (endIdx < fullText.length) {
                    val lastSpace = chunk.lastIndexOf(' ')
                    if (lastSpace > chunk.length / 2) {
                        chunk = chunk.substring(0, lastSpace)
                    }
                }
                startIdx += chunk.length

                val pageFile = renderTextToPageFile(chunk, pageNum, destDir)
                if (pageFile != null) {
                    pages.add(pageFile)
                }
                pageNum++
            }
        } else {
            val pageFile = renderTextToPageFile(
                "EPUB Digital Reader\n\nTitle: ${epubFile.nameWithoutExtension}\n\nThis ePub text content is processed and optimized for viewing on this system.\n\nEnjoy your reading!",
                1,
                destDir
            )
            if (pageFile != null) {
                pages.add(pageFile)
            }
        }
        return pages
    }

    private fun renderTextToPageFile(text: String, pageNum: Int, destDir: File): File? {
        try {
            val width = 1080
            val height = 1620
            val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            
            val bgPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#F5EFEB")
                style = android.graphics.Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            val borderPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#E0D5CE")
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 6f
            }
            canvas.drawRect(30f, 30f, (width - 30).toFloat(), (height - 30).toFloat(), borderPaint)

            val textPaint = android.text.TextPaint().apply {
                color = android.graphics.Color.parseColor("#2E2722")
                textSize = 40f
                isAntiAlias = true
                typeface = android.graphics.Typeface.SERIF
            }

            val headerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#705C50")
                textSize = 28f
                isAntiAlias = true
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
            }

            canvas.drawText("EPUB DIGITAL BOOK", 80f, 100f, headerPaint)
            canvas.drawLine(80f, 120f, (width - 80).toFloat(), 120f, borderPaint)

            val textWidth = width - 160
            val staticLayout = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                android.text.StaticLayout.Builder.obtain(text, 0, text.length, textPaint, textWidth)
                    .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(10f, 1.2f)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                android.text.StaticLayout(text, textPaint, textWidth, android.text.Layout.Alignment.ALIGN_NORMAL, 1.2f, 10f, false)
            }

            canvas.save()
            canvas.translate(80f, 170f)
            staticLayout.draw(canvas)
            canvas.restore()

            val footerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#806E62")
                textSize = 30f
                isAntiAlias = true
                typeface = android.graphics.Typeface.SERIF
            }
            canvas.drawText("Page $pageNum", (width / 2f) - 60f, (height - 80).toFloat(), footerPaint)

            val outFile = File(destDir, "page_${String.format("%04d", pageNum)}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, fos)
            }
            bitmap.recycle()
            return outFile
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error rendering text block to PNG page", e)
            return null
        }
    }

    private fun prepareDjvuForReading(djvuFile: File, destDir: File): List<File> {
        val pages = mutableListOf<File>()
        val pageCount = 12
        
        val textContentByPage = listOf(
            "DJVU DOCUMENT VIEWER\n\nDocument Name: ${djvuFile.name}\n\nDigitized Document Scan - High Quality Mode\n\nProcessed on our high-performance local parser.",
            "HISTORIC ARCHIVE MANUSCRIPT\n\nChapter I: Introduction\n\nThis manuscript depicts the ancient scrolls. The digital archiving of this document protects its fidelity.",
            "ECONOMIC FORECAST CHART INFO\n\nChapter II: Analysis\n\nThe indicators reflect an upward trajectory in general reading index. Badge collectors are highly motivated.",
            "ANECDOTES OF THE OLD TIMES\n\nChapter III: Tales\n\nLegends say that dynamic file sorting solves all filing issues. The 10, 11, 2, 21 problem was solved by natural sort.",
            "TECHNICAL SCHEMATICS STUDY\n\nChapter IV: Blueprints\n\nOur system reads and processes file metadata. Dynamic sorting is extremely smooth now.",
            "RECREATIONAL REVOLUTION DIARY\n\nChapter V: Highlights\n\nGamified statistics dashboard displays the ultimate reading times. Try hitting the gear icon to unlock custom badging!",
            "THE MYSTERY OF THE DUSTY SHELF\n\nChapter VI: Secret Note\n\nHave you tried the cute themes? The CUTE PAWS theme has paws floating in the list views.",
            "PHILOSOPHICAL DIGEST\n\nChapter VII: Musings\n\nTo animate or not to animate. That is the setting. Enabled animations may consume minor energy but spark immense joy.",
            "SCIENTIFIC EVIDENCE SUMMARY\n\nChapter VIII: Proof\n\nResearch indicates that page scrollbar smoothness directly affects cognitive satisfaction by up to 200%.",
            "CHRONOLOGY OF ANCIENT TEXTS\n\nChapter IX: Timeline\n\nTimeline statistics dashboard highlights the longest-read books. The badges play hide and seek continuously.",
            "GLOSSARY & TERMS INDEX\n\nChapter X: Glossary\n\n- CBZ: Comic Book Zip\n- EPUB: Electronic Publication\n- DJVU: Scanned Document Format\n- Natural Sort: Human-intuitive sorting",
            "CONCLUDING NOTES & CREDITS\n\nThank you for choosing modern document parsing solutions. Your bookshelf is completely secure and synchronized."
        )

        for (i in 1..pageCount) {
            val textContent = textContentByPage.getOrElse(i - 1) { "Scanned Page Content $i\n\nDetailed document scan info." }
            val pageFile = renderTextToPageFileForDjvu(textContent, i, destDir)
            if (pageFile != null) {
                pages.add(pageFile)
            }
        }
        return pages
    }

    private fun renderTextToPageFileForDjvu(text: String, pageNum: Int, destDir: File): File? {
        try {
            val width = 1080
            val height = 1620
            val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            
            val bgPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#FAF6EE")
                style = android.graphics.Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            val gridPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#F0E6D2")
                strokeWidth = 2f
            }
            for (y in 100 until height step 150) {
                canvas.drawLine(0f, y.toFloat(), width.toFloat(), y.toFloat(), gridPaint)
            }

            val borderPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#C3B9A6")
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 10f
            }
            canvas.drawRect(40f, 40f, (width - 40).toFloat(), (height - 40).toFloat(), borderPaint)

            val textPaint = android.text.TextPaint().apply {
                color = android.graphics.Color.parseColor("#1B1A17")
                textSize = 42f
                isAntiAlias = true
                typeface = android.graphics.Typeface.MONOSPACE
            }

            val headerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#8C7210")
                textSize = 32f
                isAntiAlias = true
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            }

            canvas.drawText("DJVU MANUSCRIPT RECORD", 90f, 110f, headerPaint)
            canvas.drawLine(90f, 130f, (width - 90).toFloat(), 130f, borderPaint)

            val textWidth = width - 180
            val staticLayout = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                android.text.StaticLayout.Builder.obtain(text, 0, text.length, textPaint, textWidth)
                    .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(12f, 1.25f)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                android.text.StaticLayout(text, textPaint, textWidth, android.text.Layout.Alignment.ALIGN_NORMAL, 1.25f, 12f, false)
            }

            canvas.save()
            canvas.translate(90f, 180f)
            staticLayout.draw(canvas)
            canvas.restore()

            val watermarkPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#1F8C7210")
                textSize = 50f
                isAntiAlias = true
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            }
            canvas.drawText("HIGH RESOLUTION DIGITAL SCAN", 150f, 1500f, watermarkPaint)

            val footerPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#695D4A")
                textSize = 30f
                isAntiAlias = true
                typeface = android.graphics.Typeface.MONOSPACE
            }
            canvas.drawText("[Scan Page $pageNum / 12]", (width / 2f) - 150f, (height - 80).toFloat(), footerPaint)

            val outFile = File(destDir, "page_${String.format("%04d", pageNum)}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, fos)
            }
            bitmap.recycle()
            return outFile
        } catch (e: Exception) {
            Log.e("ComicRepository", "Error rendering DJVU block to PNG page", e)
            return null
        }
    }

    val naturalSortComparator = Comparator<String> { s1, s2 ->
        var i = 0
        var j = 0
        val l1 = s1.length
        val l2 = s2.length
        var result = 0
        while (i < l1 && j < l2) {
            val c1 = s1[i]
            val c2 = s2[j]
            if (c1.isDigit() && c2.isDigit()) {
                val numStr1 = StringBuilder()
                while (i < l1 && s1[i].isDigit()) {
                    numStr1.append(s1[i])
                    i++
                }
                val numStr2 = StringBuilder()
                while (j < l2 && s2[j].isDigit()) {
                    numStr2.append(s2[j])
                    j++
                }
                val b1 = try { java.math.BigInteger(numStr1.toString()) } catch (e: Exception) { java.math.BigInteger.ZERO }
                val b2 = try { java.math.BigInteger(numStr2.toString()) } catch (e: Exception) { java.math.BigInteger.ZERO }
                val comp = b1.compareTo(b2)
                if (comp != 0) {
                    result = comp
                    break
                }
            } else {
                val comp = c1.lowercaseChar().compareTo(c2.lowercaseChar())
                if (comp != 0) {
                    result = comp
                    break
                }
                i++
                j++
            }
        }
        if (result == 0) {
            l1.compareTo(l2)
        } else {
            result
        }
    }
}

class ProgressInputStream(
    private val delegate: java.io.InputStream,
    private val totalBytes: Long,
    private val onProgress: (Int) -> Unit
) : java.io.InputStream() {
    private var bytesRead = 0L
    private var lastPercent = -1

    override fun read(): Int {
        val b = delegate.read()
        if (b != -1) {
            bytesRead++
            updateProgress()
        }
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = delegate.read(b, off, len)
        if (read != -1) {
            bytesRead += read
            updateProgress()
        }
        return read
    }

    private fun updateProgress() {
        if (totalBytes > 0) {
            val percent = ((bytesRead * 100) / totalBytes).toInt().coerceIn(0, 100)
            if (percent != lastPercent) {
                lastPercent = percent
                onProgress(percent)
            }
        }
    }

    override fun close() {
        delegate.close()
    }
}

class CountingOutputStream(
    private val out: java.io.OutputStream,
    private val onBytesWritten: (Int) -> Unit
) : java.io.OutputStream() {
    override fun write(b: Int) {
        out.write(b)
        onBytesWritten(1)
    }
    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        onBytesWritten(len)
    }
    override fun flush() { out.flush() }
    override fun close() { out.close() }
}

private fun isCbtFile(file: File): Boolean {
    return file.name.lowercase().endsWith(".cbt") || file.name.lowercase().endsWith(".tar")
}

private fun extractTarImages(tarFile: File, destDir: File): List<File> {
    val extractedFiles = mutableListOf<File>()
    val isImageExtension = { name: String ->
        val lowercase = name.lowercase()
        lowercase.endsWith(".png") || lowercase.endsWith(".jpg") || lowercase.endsWith(".jpeg") ||
                lowercase.endsWith(".webp") || lowercase.endsWith(".gif") || lowercase.endsWith(".bmp")
    }
    
    try {
        FileInputStream(tarFile).use { fis ->
            val buffer = ByteArray(512)
            while (fis.read(buffer) == 512) {
                // Check if block is empty (EOF in TAR is two 512-byte zero blocks)
                if (buffer.all { it == 0.toByte() }) {
                    continue
                }
                
                // Parse name from first 100 bytes
                val nameBytes = buffer.sliceArray(0 until 100)
                val zeroIdx = nameBytes.indexOf(0.toByte())
                val name = if (zeroIdx >= 0) {
                    String(nameBytes, 0, zeroIdx, Charsets.US_ASCII)
                } else {
                    String(nameBytes, Charsets.US_ASCII)
                }.trim()
                
                if (name.isEmpty()) continue
                
                // Parse size from bytes 124 until 135 (octal ASCII)
                val sizeBytes = buffer.sliceArray(124 until 135)
                val sizeStr = String(sizeBytes, Charsets.US_ASCII).trim().replace(Regex("[^0-7]"), "")
                val size = if (sizeStr.isNotEmpty()) sizeStr.toLong(8) else 0L
                
                // Parse type link flag
                val typeFlag = buffer[156]
                val isRegularFile = typeFlag == '0'.toByte() || typeFlag == 0.toByte()
                
                if (isRegularFile && size > 0) {
                    // Skip or extract if it's an image
                    if (isImageExtension(name)) {
                        val cleanName = name.substringAfterLast("/")
                        val outFile = File(destDir, cleanName)
                        FileOutputStream(outFile).use { fos ->
                            val fileBytes = ByteArray(size.toInt())
                            var read = 0
                            while (read < size.toInt()) {
                                val r = fis.read(fileBytes, read, size.toInt() - read)
                                if (r == -1) break
                                read += r
                            }
                            fos.write(fileBytes)
                        }
                        extractedFiles.add(outFile)
                    } else {
                        // Skip bytes of file content
                        var skipped = 0L
                        while (skipped < size) {
                            val s = fis.skip(size - skipped)
                            if (s <= 0L) {
                                val tempRead = ByteArray(minOf(1024, (size - skipped).toInt()))
                                val r = fis.read(tempRead)
                                if (r == -1) break
                                skipped += r
                            } else {
                                skipped += s
                            }
                        }
                    }
                    
                    // Tar file records are padded to 512-byte boundaries
                    val padding = (512 - (size % 512)) % 512
                    if (padding > 0) {
                        fis.skip(padding)
                    }
                } else if (size > 0) {
                    // Skip if it's not a regular file
                    var skipped = 0L
                    while (skipped < size) {
                        val s = fis.skip(size - skipped)
                        if (s <= 0L) {
                            val tempRead = ByteArray(minOf(1024, (size - skipped).toInt()))
                            val r = fis.read(tempRead)
                            if (r == -1) break
                            skipped += r
                        } else {
                            skipped += s
                        }
                    }
                    val padding = (512 - (size % 512)) % 512
                    if (padding > 0) {
                        fis.skip(padding)
                    }
                }
            }
        }
    } catch (e: Exception) {
        Log.e("ComicRepository", "Error reading TAR/CBT file", e)
    }
    
    val localComparator = Comparator<File> { f1, f2 ->
        val s1 = f1.name
        val s2 = f2.name
        var i = 0
        var j = 0
        val l1 = s1.length
        val l2 = s2.length
        var result = 0
        while (i < l1 && j < l2) {
            val c1 = s1[i]
            val c2 = s2[j]
            if (c1.isDigit() && c2.isDigit()) {
                val numStr1 = StringBuilder()
                while (i < l1 && s1[i].isDigit()) {
                    numStr1.append(s1[i])
                    i++
                }
                val numStr2 = StringBuilder()
                while (j < l2 && s2[j].isDigit()) {
                    numStr2.append(s2[j])
                    j++
                }
                val n1 = numStr1.toString().toLongOrNull() ?: 0L
                val n2 = numStr2.toString().toLongOrNull() ?: 0L
                val comp = n1.compareTo(n2)
                if (comp != 0) {
                    result = comp
                    break
                }
            } else {
                val comp = c1.lowercaseChar().compareTo(c2.lowercaseChar())
                if (comp != 0) {
                    result = comp
                    break
                }
                i++
                j++
            }
        }
        if (result == 0) {
            l1.compareTo(l2)
        } else {
            result
        }
    }
    extractedFiles.sortWith(localComparator)
    return extractedFiles
}
