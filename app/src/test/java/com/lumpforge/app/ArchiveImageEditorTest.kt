package com.lumpforge.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun mapsTouchCoordinatesToSourcePixelsAndRejectsOutsidePoints() {
        val view = ImageViewportTransform()
        val center = view.toImagePoint(
            viewportX = 100f,
            viewportY = 75f,
            viewportWidth = 200f,
            viewportHeight = 150f,
            imageWidth = 100,
            imageHeight = 100
        )
        assertTrue(center != null)
        assertEquals(50f, center!!.x, 0.001f)
        assertEquals(50f, center.y, 0.001f)

        assertNull(
            view.toImagePoint(
                viewportX = 10f,
                viewportY = 75f,
                viewportWidth = 200f,
                viewportHeight = 150f,
                imageWidth = 100,
                imageHeight = 100
            )
        )
    }

    @Test
    fun pinchZoomKeepsThePixelUnderTheFingersAnchored() {
        val view = ImageViewportTransform()
        val before = view.toImagePoint(
            viewportX = 170f,
            viewportY = 140f,
            viewportWidth = 400f,
            viewportHeight = 300f,
            imageWidth = 200,
            imageHeight = 100
        )!!

        val zoomed = view.zoomAround(
            zoomFactor = 2f,
            previousCentroidX = 170f,
            previousCentroidY = 140f,
            currentCentroidX = 190f,
            currentCentroidY = 150f,
            viewportWidth = 400f,
            viewportHeight = 300f,
            imageWidth = 200,
            imageHeight = 100
        )
        val after = zoomed.toImagePoint(
            viewportX = 190f,
            viewportY = 150f,
            viewportWidth = 400f,
            viewportHeight = 300f,
            imageWidth = 200,
            imageHeight = 100
        )!!

        assertEquals(before.x, after.x, 0.001f)
        assertEquals(before.y, after.y, 0.001f)
        assertEquals(2f, zoomed.zoom, 0.001f)
    }

    @Test
    fun zoomAndPanStayWithinSupportedBounds() {
        val view = ImageViewportTransform().zoomAround(
            zoomFactor = 100f,
            previousCentroidX = 100f,
            previousCentroidY = 100f,
            currentCentroidX = 100f,
            currentCentroidY = 100f,
            viewportWidth = 200f,
            viewportHeight = 200f,
            imageWidth = 100,
            imageHeight = 100
        )
        assertEquals(ImageViewportTransform.MAX_ZOOM, view.zoom, 0.001f)

        val panned = view.panBy(
            deltaX = 100_000f,
            deltaY = -100_000f,
            viewportWidth = 200f,
            viewportHeight = 200f,
            imageWidth = 100,
            imageHeight = 100
        )
        val renderedSize = 100f * 2f * ImageViewportTransform.MAX_ZOOM
        val limit = (renderedSize - 200f) / 2f
        assertEquals(limit, panned.panX, 0.001f)
        assertEquals(-limit, panned.panY, 0.001f)
    }

    @Test
    fun shapeBoundsAreNormalizedRegardlessOfDragDirection() {
        val bounds = imageEditBounds(
            listOf(
                ImageEditPoint(x = 90f, y = 70f),
                ImageEditPoint(x = 15f, y = 20f)
            )
        )
        assertTrue(bounds != null)
        assertEquals(15f, bounds!!.left, 0.001f)
        assertEquals(20f, bounds.top, 0.001f)
        assertEquals(90f, bounds.right, 0.001f)
        assertEquals(70f, bounds.bottom, 0.001f)
    }

    @Test
    fun shapeBoundsReturnNullForEmptyStrokes() {
        assertNull(imageEditBounds(emptyList()))
    }

    @Test
    fun imageEditorProvidesPixelArtDrawingAndSamplingTools() {
        assertTrue(ImageEditTool.BRUSH in ImageEditTool.entries)
        assertTrue(ImageEditTool.ERASER in ImageEditTool.entries)
        assertTrue(ImageEditTool.LINE in ImageEditTool.entries)
        assertTrue(ImageEditTool.RECTANGLE in ImageEditTool.entries)
        assertTrue(ImageEditTool.ELLIPSE in ImageEditTool.entries)
        assertTrue(ImageEditTool.EYEDROPPER in ImageEditTool.entries)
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
