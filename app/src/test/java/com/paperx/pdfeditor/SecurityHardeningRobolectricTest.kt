package com.paperx.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paperx.pdfeditor.data.local.PaperXDatabase
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.model.SavedSignatureEntity
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.ui.screens.resolvePrintablePdfFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SecurityHardeningRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: PaperXDatabase
    private lateinit var repo: DocumentRepository
    private lateinit var externalDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PaperXDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = DocumentRepository(
            context = context,
            documentDao = db.documentDao(),
            bookmarkDao = db.bookmarkDao(),
            signatureDao = db.signatureDao(),
        )
        repo.documentsDir.listFiles()?.forEach { it.deleteRecursively() }
        repo.signaturesDir.listFiles()?.forEach { it.deleteRecursively() }
        repo.tempDir.listFiles()?.forEach { it.deleteRecursively() }
        externalDir = File(context.cacheDir, "security_ext_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        externalDir.deleteRecursively()
        repo.tempDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    @Test
    fun cleanupStaleTempFiles_removesAllUnlockedCopiesOnStartupAndOldTmpFiles() {
        val tempDir = File(context.cacheDir, "temp").apply { mkdirs() }
        val twoHoursAgo = System.currentTimeMillis() - 2L * 60L * 60L * 1000L

        val freshUnlocked = File(tempDir, "unlocked_fresh.pdf").apply { writeText("secret") }
        val oldUnlocked = File(tempDir, "unlocked_old.pdf").apply {
            writeText("old-secret")
            setLastModified(twoHoursAgo)
        }
        val freshAppend = File(tempDir, "append_in_progress.pdf").apply { writeText("active") }
        val oldImportTmp = File(tempDir, ".import_99.tmp").apply {
            writeText("stale")
            setLastModified(twoHoursAgo)
        }
        val oldAtomicTmp = File(tempDir, ".paperx_save.tmp").apply {
            writeText("stale")
            setLastModified(twoHoursAgo)
        }
        val unrelatedOld = File(tempDir, "keep_me.txt").apply {
            writeText("unrelated")
            setLastModified(twoHoursAgo)
        }

        val removed = repo.cleanupStaleTempFiles(removeAllUnlocked = true)

        assertEquals(4, removed)
        assertFalse("Fresh unlocked copy must be swept on cold start", freshUnlocked.exists())
        assertFalse("Old unlocked copy must be swept on cold start", oldUnlocked.exists())
        assertFalse("Old .import_*.tmp must be swept", oldImportTmp.exists())
        assertFalse("Old .paperx_*.tmp must be swept", oldAtomicTmp.exists())
        assertTrue("Fresh append_* in progress must remain", freshAppend.exists())
        assertTrue("Unrelated file must remain untouched", unrelatedOld.exists())
    }

    @Test
    fun cleanupStaleTempFiles_whenNotRemovingAll_keepsFreshUnlockedCopy() {
        val tempDir = File(context.cacheDir, "temp").apply { mkdirs() }
        val twoHoursAgo = System.currentTimeMillis() - 2L * 60L * 60L * 1000L

        val freshUnlocked = File(tempDir, "unlocked_active.pdf").apply { writeText("active-session") }
        val oldUnlocked = File(tempDir, "unlocked_expired.pdf").apply {
            writeText("expired")
            setLastModified(twoHoursAgo)
        }

        val removed = repo.cleanupStaleTempFiles(removeAllUnlocked = false)

        assertEquals(1, removed)
        assertTrue("Fresh unlocked copy should stay during active session", freshUnlocked.exists())
        assertFalse("Expired unlocked copy should be deleted", oldUnlocked.exists())
    }

    @Test
    fun deleteIfContained_blocksPathTraversalAndPrefixBypass() {
        val outsideViaTraversal = File(repo.documentsDir.parentFile, "outside.pdf").apply {
            writeText("do-not-delete")
        }
        val siblingPrefixDir = File(repo.documentsDir.parentFile, "${repo.documentsDir.name}_other").apply {
            mkdirs()
        }
        val prefixBypassFile = File(siblingPrefixDir, "secret.pdf").apply {
            writeText("do-not-delete-prefix")
        }
        val traversalRef = File(repo.documentsDir, "../outside.pdf")
        val validFile = File(repo.documentsDir, "allowed.pdf").apply {
            writeText("safe-to-delete")
        }

        try {
            assertFalse(repo.isInsideDirectory(traversalRef, repo.documentsDir))
            assertFalse(repo.isInsideDirectory(prefixBypassFile, repo.documentsDir))
            assertTrue(repo.isInsideDirectory(validFile, repo.documentsDir))

            assertFalse(repo.deleteIfContained(traversalRef, repo.documentsDir))
            assertFalse(repo.deleteIfContained(prefixBypassFile, repo.documentsDir))
            assertTrue(outsideViaTraversal.exists())
            assertTrue(prefixBypassFile.exists())

            assertTrue(repo.deleteIfContained(validFile, repo.documentsDir))
            assertFalse(validFile.exists())
        } finally {
            outsideViaTraversal.delete()
            siblingPrefixDir.deleteRecursively()
        }
    }

    @Test
    fun repositoryDelete_removesDbRecordWithoutDeletingFilesOutsideAllowedDir() = runTest {
        val outsidePdf = File(externalDir, "precious.pdf").apply { writeText("keep") }
        val insidePdf = File(repo.documentsDir, "owned.pdf").apply { writeText("remove") }

        val outsideId = db.documentDao().insert(
            PdfDocumentEntity(
                displayName = "Outside",
                filePath = outsidePdf.absolutePath,
                sizeBytes = outsidePdf.length(),
                pageCount = 1,
                createdAt = 1L,
                lastOpenedAt = 1L,
            ),
        )
        val insideId = db.documentDao().insert(
            PdfDocumentEntity(
                displayName = "Inside",
                filePath = insidePdf.absolutePath,
                sizeBytes = insidePdf.length(),
                pageCount = 1,
                createdAt = 2L,
                lastOpenedAt = 2L,
            ),
        )

        val docsById = repo.allDocuments.first().associateBy { it.id }
        repo.delete(docsById.getValue(outsideId))
        repo.delete(docsById.getValue(insideId))

        assertTrue("Repository delete must not delete files outside documentsDir", outsidePdf.exists())
        assertFalse("Repository delete must delete owned PDFs inside documentsDir", insidePdf.exists())
        assertTrue(repo.allDocuments.first().isEmpty())
    }

    @Test
    fun repositoryDeleteSignature_removesDbRecordWithoutDeletingOutsideFiles() = runTest {
        val outsidePng = File(externalDir, "outside_sig.png").apply { writeText("keep") }
        val insidePng = File(repo.signaturesDir, "owned_sig.png").apply { writeText("remove") }

        val outsideId = db.signatureDao().insert(
            SavedSignatureEntity(name = "Outside Sig", pngPath = outsidePng.absolutePath, createdAt = 1L),
        )
        val insideId = db.signatureDao().insert(
            SavedSignatureEntity(name = "Inside Sig", pngPath = insidePng.absolutePath, createdAt = 2L),
        )

        val sigsById = repo.savedSignatures.first().associateBy { it.id }
        repo.deleteSignature(sigsById.getValue(outsideId))
        repo.deleteSignature(sigsById.getValue(insideId))

        assertTrue("Signature delete must not delete files outside signaturesDir", outsidePng.exists())
        assertFalse("Signature delete must delete owned files inside signaturesDir", insidePng.exists())
        assertTrue(repo.savedSignatures.first().isEmpty())
    }

    @Test
    fun resolvePrintablePdfFile_usesUnlockedActiveFileAndBlocksLockedOriginal() {
        val encryptedOriginal = File(externalDir, "encrypted.pdf").apply { writeText("enc") }
        val decryptedActive = File(externalDir, "unlocked.pdf").apply { writeText("dec") }
        val plainOriginal = File(externalDir, "plain.pdf").apply { writeText("plain") }

        assertNull(
            "Locked password-protected PDF must never fall back to encrypted original",
            resolvePrintablePdfFile(
                isPasswordProtected = true,
                activeFile = null,
                originalFile = encryptedOriginal,
            ),
        )
        assertSame(
            "Unlocked password-protected PDF must print the decrypted active file",
            decryptedActive,
            resolvePrintablePdfFile(
                isPasswordProtected = true,
                activeFile = decryptedActive,
                originalFile = encryptedOriginal,
            ),
        )
        assertSame(
            "Unprotected PDF should print originalFile when activeFile is null",
            plainOriginal,
            resolvePrintablePdfFile(
                isPasswordProtected = false,
                activeFile = null,
                originalFile = plainOriginal,
            ),
        )
    }

    @Test
    fun backupAndDataExtractionRules_excludeSensitiveUserData() {
        val requiredExclusions = setOf(
            "file:documents/",
            "file:signatures/",
            "file:datastore/",
            "database:paperx_db",
            "database:paperx_db-wal",
            "database:paperx_db-shm",
            "database:paperx_db-journal",
            "sharedpref:device.xml",
        )

        val legacyDoc = parseXml(locateProjectFile("src/main/res/xml/backup_rules.xml"))
        val legacyExclusions = extractExclusions(legacyDoc.documentElement)
        assertTrue(
            "backup_rules.xml missing exclusions: ${requiredExclusions - legacyExclusions}",
            legacyExclusions.containsAll(requiredExclusions),
        )

        val extractionDoc = parseXml(locateProjectFile("src/main/res/xml/data_extraction_rules.xml"))
        val cloudBackupNode = extractionDoc.getElementsByTagName("cloud-backup").item(0) as Element
        val deviceTransferNode = extractionDoc.getElementsByTagName("device-transfer").item(0) as Element

        val cloudExclusions = extractExclusions(cloudBackupNode)
        val transferExclusions = extractExclusions(deviceTransferNode)

        assertTrue(
            "cloud-backup missing exclusions: ${requiredExclusions - cloudExclusions}",
            cloudExclusions.containsAll(requiredExclusions),
        )
        assertTrue(
            "device-transfer missing exclusions: ${requiredExclusions - transferExclusions}",
            transferExclusions.containsAll(requiredExclusions),
        )
    }

    @Test
    fun fileProviderAndManifest_keepTempCacheUnexposedAndOffline() {
        val filePathsDoc = parseXml(locateProjectFile("src/main/res/xml/file_paths.xml"))
        val allPaths = mutableListOf<String>()
        val children = filePathsDoc.documentElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element) {
                allPaths.add(node.getAttribute("path"))
            }
        }
        assertFalse(
            "FileProvider must never expose cache/temp/ where decrypted PDFs reside",
            allPaths.any { it.trim('/').equals("temp", ignoreCase = true) || it.contains("temp/") },
        )

        val manifestDoc = parseXml(locateProjectFile("src/main/AndroidManifest.xml"))
        val permissions = mutableListOf<String>()
        val permNodes = manifestDoc.getElementsByTagName("uses-permission")
        for (i in 0 until permNodes.length) {
            val el = permNodes.item(i) as Element
            permissions.add(el.getAttribute("android:name"))
        }
        assertFalse(
            "PaperX must remain offline without INTERNET permission",
            permissions.contains("android.permission.INTERNET"),
        )
        assertFalse(
            "Must not request broad READ_EXTERNAL_STORAGE",
            permissions.contains("android.permission.READ_EXTERNAL_STORAGE"),
        )
        assertFalse(
            "Must not request READ_MEDIA_IMAGES",
            permissions.contains("android.permission.READ_MEDIA_IMAGES"),
        )
    }

    @Test
    fun readExifRotation_withAndroidXExifInterfaceReadsAllOrientations() {
        val cases = listOf(
            ExifInterface.ORIENTATION_NORMAL to 0,
            ExifInterface.ORIENTATION_ROTATE_90 to 90,
            ExifInterface.ORIENTATION_ROTATE_180 to 180,
            ExifInterface.ORIENTATION_ROTATE_270 to 270,
        )
        cases.forEach { (orientation, expectedDegrees) ->
            val jpeg = File(externalDir, "exif_${expectedDegrees}.jpg")
            val bmp = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
            try {
                FileOutputStream(jpeg).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
            } finally {
                bmp.recycle()
            }
            ExifInterface(jpeg.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
            assertEquals(
                "Expected EXIF rotation $expectedDegrees for orientation=$orientation",
                expectedDegrees,
                ImageFilterPipeline.readExifRotation(jpeg),
            )
        }
    }

    private fun extractExclusions(parent: Element): Set<String> {
        val result = mutableSetOf<String>()
        val excludes = parent.getElementsByTagName("exclude")
        for (i in 0 until excludes.length) {
            val el = excludes.item(i) as Element
            result.add("${el.getAttribute("domain")}:${el.getAttribute("path")}")
        }
        return result
    }

    private fun parseXml(file: File) = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(file)

    private fun locateProjectFile(relativeToApp: String): File {
        val direct = File(relativeToApp)
        if (direct.exists()) return direct
        val fromRoot = File("app/$relativeToApp")
        if (fromRoot.exists()) return fromRoot
        throw AssertionError("Could not locate $relativeToApp from ${File(".").absolutePath}")
    }
}
