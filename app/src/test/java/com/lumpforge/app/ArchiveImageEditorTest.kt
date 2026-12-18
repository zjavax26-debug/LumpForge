package com.lumpforge.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveImageEditorTest {
    @Test
    fun acceptsPngExtensionsRegardlessOfCaseAndArchiveFolder() {
        assertTrue(ArchiveImageEditor.isSupportedPngName("sprites/TROOA1.png"))
        assertTrue(ArchiveImageEditor.isSupportedPngName("sprites/TROOA1.PNG"))
        assertTrue(ArchiveImageEditor.isSupportedPngName("TROOA1.PnG"))
    }

    @Test
    fun rejectsNonPngImagesForLosslessEditor() {
        assertFalse(ArchiveImageEditor.isSupportedPngName("sprites/TROOA1.jpg"))
        assertFalse(ArchiveImageEditor.isSupportedPngName("textures/door.webp"))
        assertFalse(ArchiveImageEditor.isSupportedPngName("sprites/TROOA1"))
    }

    @Test
    fun validatesPngSignatureBeforeDecoding() {
        val validHeader = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        )
        assertTrue(ArchiveImageEditor.hasPngSignature(validHeader))
        assertFalse(ArchiveImageEditor.hasPngSignature("not a png".toByteArray()))
        assertFalse(ArchiveImageEditor.hasPngSignature(validHeader.copyOf(7)))
    }
}
