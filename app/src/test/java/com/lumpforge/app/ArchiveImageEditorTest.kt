package com.lumpforge.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
        assertTrue(ImageEditTool.FILL in ImageEditTool.entries)
        assertTrue(ImageEditTool.SELECT_RECTANGLE in ImageEditTool.entries)
        assertTrue(ImageEditTool.SELECT_FREE in ImageEditTool.entries)
        assertTrue(ImageEditTool.MOVE_SELECTION in ImageEditTool.entries)
        assertTrue(ImageEditTool.CUT_SELECTION in ImageEditTool.entries)
        assertTrue(ImageEditTool.DELETE_SELECTION in ImageEditTool.entries)
        assertTrue(ImageEditTool.PASTE_SELECTION in ImageEditTool.entries)
        assertTrue(ImageEditTool.FLIP_HORIZONTAL_SELECTION in ImageEditTool.entries)
        assertTrue(ImageEditTool.FLIP_VERTICAL_SELECTION in ImageEditTool.entries)
        assertTrue(ImageEditTool.ROTATE_SELECTION_CLOCKWISE in ImageEditTool.entries)
        assertTrue(ImageEditTool.ROTATE_SELECTION_COUNTERCLOCKWISE in ImageEditTool.entries)
    }

    private fun transformClipboard(): ImageEditClipboard = ImageEditClipboard(
        left = 4,
        top = 7,
        width = 2,
        height = 3,
        pixels = intArrayOf(1, 2, 3, 4, 5, 6),
        mask = booleanArrayOf(true, false, true, true, false, true),
        selection = ImageEditSelection(
            points = listOf(
                ImageEditPoint(0f, 0f),
                ImageEditPoint(1f, 0f),
                ImageEditPoint(1f, 2f),
                ImageEditPoint(0f, 2f)
            ),
            rectangular = true
        )
    )

    @Test
    fun horizontalFlipMirrorsPixelsAndMaskWithoutChangingDimensions() {
        val result = transformImageClipboard(
            transformClipboard(),
            ImageEditTransform.FLIP_HORIZONTAL
        )
        assertEquals(2, result.width)
        assertEquals(3, result.height)
        assertEquals(listOf(2, 1, 4, 3, 6, 5), result.pixels.toList())
        assertEquals(listOf(false, true, true, true, true, false), result.mask.toList())
        assertEquals(4, result.left)
        assertEquals(7, result.top)
    }

    @Test
    fun verticalFlipMirrorsRowsAndPreservesSelectionMask() {
        val result = transformImageClipboard(
            transformClipboard(),
            ImageEditTransform.FLIP_VERTICAL
        )
        assertEquals(listOf(5, 6, 3, 4, 1, 2), result.pixels.toList())
        assertEquals(listOf(false, true, true, true, true, false), result.mask.toList())
    }

    @Test
    fun clockwiseRotationSwapsDimensionsAndRotatesPixelsAndMask() {
        val result = transformImageClipboard(
            transformClipboard(),
            ImageEditTransform.ROTATE_CLOCKWISE
        )
        assertEquals(3, result.width)
        assertEquals(2, result.height)
        assertEquals(listOf(5, 3, 1, 6, 4, 2), result.pixels.toList())
        assertEquals(listOf(false, true, true, true, true, false), result.mask.toList())
        assertEquals(ImageEditPoint(2f, 0f), result.selection.points.first())
        assertEquals(ImageEditPoint(0f, 1f), result.selection.points[2])
    }

    @Test
    fun counterclockwiseRotationSwapsDimensionsAndRotatesPixelsAndMask() {
        val result = transformImageClipboard(
            transformClipboard(),
            ImageEditTransform.ROTATE_COUNTERCLOCKWISE
        )
        assertEquals(3, result.width)
        assertEquals(2, result.height)
        assertEquals(listOf(2, 4, 6, 1, 3, 5), result.pixels.toList())
        assertEquals(listOf(false, true, true, true, true, false), result.mask.toList())
    }

    @Test
    fun transformsPreserveFullyTransparentPixelsAndTheirSelectionMask() {
        val source = transformClipboard().copy(
            pixels = intArrayOf(0x00000000, 2, 3, 4, 5, 6)
        )
        val flipped = transformImageClipboard(
            source,
            ImageEditTransform.FLIP_HORIZONTAL
        )

        assertEquals(0x00000000, flipped.pixels[1])
        assertTrue(flipped.mask[1])
    }

    @Test
    fun rectangularSelectionBuildsAnInclusivePixelMask() {
        val selection = rectangleImageSelection(
            ImageEditPoint(1f, 1f),
            ImageEditPoint(3f, 2f)
        )
        val mask = createImageSelectionMask(selection, imageWidth = 5, imageHeight = 4)

        assertEquals(ImageEditPixelBounds(1, 1, 4, 3), mask.bounds)
        assertEquals(6, mask.selected.count { it })
        assertTrue(mask.selected.all { it })
    }

    @Test
    fun freeSelectionUsesPolygonInteriorAndExcludesOutsidePixels() {
        val selection = ImageEditSelection(
            points = listOf(
                ImageEditPoint(0f, 0f),
                ImageEditPoint(4f, 0f),
                ImageEditPoint(0f, 4f)
            ),
            rectangular = false
        )
        val mask = createImageSelectionMask(selection, imageWidth = 5, imageHeight = 5)

        assertTrue(mask.selected[0])
        assertTrue(mask.selected[1])
        assertTrue(mask.selected[3])
        assertTrue(mask.selected[5])
        assertFalse(mask.selected[2 * mask.bounds.width + 2])
        assertEquals(10, mask.selected.count { it })
    }

    @Test
    fun freeSelectionRequiresAtLeastThreePoints() {
        val selection = ImageEditSelection(
            points = listOf(ImageEditPoint(1f, 1f), ImageEditPoint(3f, 3f)),
            rectangular = false
        )
        assertThrows(IllegalArgumentException::class.java) {
            createImageSelectionMask(selection, imageWidth = 8, imageHeight = 8)
        }
    }

    @Test
    fun selectionMaskRejectsOversizedAreasBeforeAllocating() {
        val selection = rectangleImageSelection(
            ImageEditPoint(0f, 0f),
            ImageEditPoint(3f, 3f)
        )
        assertThrows(IllegalArgumentException::class.java) {
            createImageSelectionMask(
                selection,
                imageWidth = 8,
                imageHeight = 8,
                maxPixels = 8L
            )
        }
    }

    @Test
    fun moveSelectionOffsetIsClampedToKeepTheSelectionInsideTheImage() {
        val selection = rectangleImageSelection(
            ImageEditPoint(1f, 1f),
            ImageEditPoint(3f, 2f)
        )
        val offset = clampImageSelectionOffset(
            selection,
            deltaX = 20,
            deltaY = -20,
            imageWidth = 10,
            imageHeight = 10
        )
        assertEquals(6, offset.first)
        assertEquals(-1, offset.second)
    }

    @Test
    fun translatingSelectionPreservesItsShapeAndMovesEveryVertex() {
        val selection = rectangleImageSelection(
            ImageEditPoint(1f, 2f),
            ImageEditPoint(4f, 5f)
        )
        val moved = translateImageSelection(selection, 3, -1)

        assertTrue(moved.rectangular)
        assertEquals(ImageEditPoint(4f, 1f), moved.points.first())
        assertEquals(ImageEditPoint(7f, 4f), moved.points[2])
    }

    @Test
    fun selectionClipboardKeepsTransparentSelectedPixelsDistinctFromUnselectedArea() {
        val clipboard = ImageEditClipboard(
            left = 2,
            top = 3,
            width = 2,
            height = 1,
            pixels = intArrayOf(0x00000000, 0xFFFF0000.toInt()),
            mask = booleanArrayOf(true, false),
            selection = ImageEditSelection(
                listOf(ImageEditPoint(0f, 0f)),
                rectangular = true
            )
        )
        assertEquals(0x00000000, clipboard.pixels[0])
        assertTrue(clipboard.mask[0])
        assertFalse(clipboard.mask[1])
    }

    @Test
    fun floodFillReplacesOnlyTheConnectedRegionAndKeepsBoundaries() {
        val wall = 0xFF000000.toInt()
        val inside = 0xFFCC2200.toInt()
        val fill = 0xFF2255CC.toInt()
        val pixels = IntArray(25) { wall }
        for (y in 1..3) {
            for (x in 1..3) pixels[y * 5 + x] = inside
        }

        val changed = floodFillPixels(
            pixels = pixels,
            width = 5,
            height = 5,
            startX = 2,
            startY = 2,
            fillColor = fill
        )

        assertEquals(9, changed)
        for (y in 0 until 5) {
            for (x in 0 until 5) {
                assertEquals(if (x in 1..3 && y in 1..3) fill else wall, pixels[y * 5 + x])
            }
        }
    }

    @Test
    fun floodFillUsesFourWayConnectivityNotDiagonalConnectivity() {
        val target = 0xFF101010.toInt()
        val boundary = 0xFFFFFFFF.toInt()
        val fill = 0xFFFF0000.toInt()
        val pixels = intArrayOf(
            target, boundary, boundary,
            boundary, target, boundary,
            boundary, boundary, target
        )

        val changed = floodFillPixels(
            pixels, width = 3, height = 3,
            startX = 0, startY = 0, fillColor = fill
        )

        assertEquals(1, changed)
        assertEquals(fill, pixels[0])
        assertEquals(target, pixels[4])
        assertEquals(target, pixels[8])
    }

    @Test
    fun floodFillToleranceComparesEachPixelWithTheOriginalSeedColor() {
        val pixels = intArrayOf(
            0xFF101010.toInt(),
            0xFF121212.toInt(),
            0xFF151515.toInt(),
            0xFF303030.toInt()
        )
        val fill = 0xFF00AA00.toInt()

        val changed = floodFillPixels(
            pixels, width = 4, height = 1,
            startX = 0, startY = 0, fillColor = fill, tolerance = 2
        )

        assertEquals(2, changed)
        assertEquals(fill, pixels[0])
        assertEquals(fill, pixels[1])
        assertEquals(0xFF151515.toInt(), pixels[2])
        assertEquals(0xFF303030.toInt(), pixels[3])
    }

    @Test
    fun floodFillCanRecolorToASimilarShadeInsideToleranceWithoutRevisitingRows() {
        val target = 0xFF101010.toInt()
        val replacement = 0xFF121212.toInt()
        val pixels = intArrayOf(target, target, target, target)

        val changed = floodFillPixels(
            pixels, width = 2, height = 2,
            startX = 0, startY = 0,
            fillColor = replacement, tolerance = 2
        )

        assertEquals(4, changed)
        assertTrue(pixels.all { it == replacement })
    }

    @Test
    fun floodFillTreatsAllFullyTransparentPixelsAsTheSameRegion() {
        val pixels = intArrayOf(
            0x00112233,
            0x00ABCDEF,
            0xFF000000.toInt()
        )
        val fill = 0xFFFF00FF.toInt()

        val changed = floodFillPixels(
            pixels, width = 3, height = 1,
            startX = 0, startY = 0, fillColor = fill
        )

        assertEquals(2, changed)
        assertEquals(fill, pixels[0])
        assertEquals(fill, pixels[1])
        assertEquals(0xFF000000.toInt(), pixels[2])
    }

    @Test
    fun floodFillReturnsZeroWhenReplacementAlreadyMatchesTheSeed() {
        val target = 0xFF345678.toInt()
        val pixels = intArrayOf(target, target, 0xFFFFFFFF.toInt())
        val changed = floodFillPixels(
            pixels, width = 3, height = 1,
            startX = 0, startY = 0, fillColor = target
        )
        assertEquals(0, changed)
        assertEquals(target, pixels[1])
    }

    @Test
    fun floodFillRejectsInvalidDimensionsAndSeedCoordinates() {
        assertThrows(IllegalArgumentException::class.java) {
            floodFillPixels(intArrayOf(1, 2), width = 3, height = 1, startX = 0, startY = 0, fillColor = 3)
        }
        assertThrows(IllegalArgumentException::class.java) {
            floodFillPixels(intArrayOf(1, 2, 3, 4), width = 2, height = 2, startX = 2, startY = 0, fillColor = 3)
        }
    }

    @Test
    fun floodFillHasAMemoryGuardBelowTheGeneralImageEditorLimit() {
        assertTrue(ArchiveImageEditor.MAX_FLOOD_FILL_PIXELS > 0L)
        assertTrue(
            ArchiveImageEditor.MAX_FLOOD_FILL_PIXELS <
                ArchiveImageEditor.MAX_IMAGE_PIXELS
        )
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
