package com.example.engine

import android.graphics.Bitmap
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class GifMetadata(
    val width: Int,
    val height: Int,
    val frameCount: Int,
    val totalDurationMs: Long,
    val minFrameDelayMs: Long = 100L
) {
    val maxFps: Float
        get() = (1000f / minFrameDelayMs.coerceAtLeast(16L).toFloat()).coerceIn(1f, 60f)

    val frameIntervalMs: Long
        get() = minFrameDelayMs.coerceIn(16L, 100L)
}

data class GifDecodedFrame(
    val bitmap: Bitmap,
    val startMs: Long,
    val endMs: Long
)

data class DecodedGifSequence(
    val width: Int,
    val height: Int,
    val totalDurationMs: Long,
    val frames: List<GifDecodedFrame>,
    val minFrameDelayMs: Long = 100L
) {
    val maxFps: Float
        get() = (1000f / minFrameDelayMs.coerceAtLeast(16L).toFloat()).coerceIn(1f, 60f)

    val totalByteSize: Int
        get() = frames.sumOf { it.bitmap.allocationByteCount.coerceAtLeast(1024) }

    fun frameAt(sourceTimeMs: Long): Bitmap? {
        if (frames.isEmpty()) return null
        if (frames.size == 1 || totalDurationMs <= 0L) {
            return frames.first().bitmap.takeIf { !it.isRecycled }
        }
        val wrapped = ((sourceTimeMs % totalDurationMs) + totalDurationMs) % totalDurationMs
        var lo = 0
        var hi = frames.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val f = frames[mid]
            when {
                wrapped < f.startMs -> hi = mid - 1
                wrapped >= f.endMs -> lo = mid + 1
                else -> return f.bitmap.takeIf { !it.isRecycled }
            }
        }
        return frames.lastOrNull()?.bitmap?.takeIf { !it.isRecycled }
    }
}

/**
 * Pure-Kotlin GIF87a/GIF89a decoder with full Graphic Control Extension disposal handling,
 * transparent color index support, LZW decompression, interlacing, native FPS detection,
 * and memory-budgeted LRU caching so multi-frame animated GIFs play at full native speed.
 */
object GifFrameDecoder {
    private const val MAX_CACHE_BYTES = 48 * 1024 * 1024
    private const val MAX_SINGLE_SEQUENCE_BYTES = 32 * 1024 * 1024L
    private const val MAX_DECODED_FRAMES = 360
    private const val MAX_STACK_SIZE = 4096

    private val sequenceCache = object : LruCache<String, DecodedGifSequence>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: DecodedGifSequence): Int =
            value.totalByteSize.coerceAtLeast(1024)
    }
    private val latestSequenceByUri = ConcurrentHashMap<String, DecodedGifSequence>()
    private val decodeLocks = ConcurrentHashMap<String, Any>()

    fun clearCache() {
        sequenceCache.evictAll()
        latestSequenceByUri.clear()
        decodeLocks.clear()
    }

    fun isGifHeader(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length < 6) return false
        return bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
    }

    private fun decodeDelayMs(delayCs: Int): Long = when {
        delayCs <= 0 -> 100L
        delayCs == 1 -> 16L
        else -> delayCs * 10L
    }

    fun parseMetadata(bytes: ByteArray): GifMetadata? {
        if (!isGifHeader(bytes)) return null
        val reader = ByteReader(bytes)
        reader.skip(6)
        if (reader.remaining() < 7) return null
        val width = reader.readU16()
        val height = reader.readU16()
        val packed = reader.readU8()
        reader.skip(2) // bgColorIndex, pixelAspect
        if ((packed and 0x80) != 0) {
            val gctCount = 1 shl ((packed and 0x07) + 1)
            reader.skip(gctCount * 3)
        }

        var frameCount = 0
        var totalDurationMs = 0L
        var pendingDelayMs = 100L
        var minDelayMs = Long.MAX_VALUE

        while (reader.remaining() > 0) {
            when (val blockId = reader.readU8()) {
                0x3B -> break // Trailer
                0x21 -> {
                    if (reader.remaining() <= 0) break
                    val label = reader.readU8()
                    if (label == 0xF9 && reader.remaining() >= 5) {
                        val subSize = reader.readU8()
                        if (subSize >= 4 && reader.remaining() >= subSize) {
                            reader.readU8() // packed
                            val delayCs = reader.readU16()
                            pendingDelayMs = decodeDelayMs(delayCs)
                            reader.skip(subSize - 3)
                        } else {
                            reader.skip(subSize)
                        }
                        skipDataSubBlocks(reader)
                    } else {
                        skipDataSubBlocks(reader)
                    }
                }
                0x2C -> {
                    if (reader.remaining() < 9) break
                    reader.skip(8) // x, y, w, h
                    val imgPacked = reader.readU8()
                    if ((imgPacked and 0x80) != 0) {
                        val lctCount = 1 shl ((imgPacked and 0x07) + 1)
                        reader.skip(lctCount * 3)
                    }
                    if (reader.remaining() <= 0) break
                    reader.readU8() // LZW min code size
                    skipDataSubBlocks(reader)
                    frameCount++
                    totalDurationMs += pendingDelayMs
                    if (pendingDelayMs < minDelayMs) {
                        minDelayMs = pendingDelayMs
                    }
                    pendingDelayMs = 100L
                }
                0x00 -> Unit
                else -> break
            }
        }
        return if (frameCount > 0 && width > 0 && height > 0) {
            GifMetadata(
                width = width,
                height = height,
                frameCount = frameCount,
                totalDurationMs = totalDurationMs.coerceAtLeast(100L),
                minFrameDelayMs = minDelayMs.takeIf { it != Long.MAX_VALUE } ?: 100L
            )
        } else {
            null
        }
    }

    fun getCachedSequence(cacheKey: String, maxEdgePx: Int): DecodedGifSequence? {
        val fullKey = "$cacheKey@$maxEdgePx"
        sequenceCache.get(fullKey)?.let { existing ->
            if (existing.frames.isNotEmpty() && existing.frames.none { it.bitmap.isRecycled }) {
                return existing
            }
        }
        latestSequenceByUri[cacheKey]?.let { existing ->
            if (existing.frames.isNotEmpty() && existing.frames.none { it.bitmap.isRecycled }) {
                return existing
            }
        }
        return null
    }

    fun getCachedFrameAt(cacheKey: String, maxEdgePx: Int, sourceTimeMs: Long): Bitmap? =
        getCachedSequence(cacheKey, maxEdgePx)?.frameAt(sourceTimeMs)

    fun getOrDecodeSequence(
        cacheKey: String,
        bytes: ByteArray,
        maxEdgePx: Int
    ): DecodedGifSequence? {
        val fullKey = "$cacheKey@$maxEdgePx"
        sequenceCache.get(fullKey)?.let { existing ->
            if (existing.frames.isNotEmpty() && existing.frames.none { it.bitmap.isRecycled }) {
                return existing
            }
        }
        val keyLock = decodeLocks.getOrPut(cacheKey) { Any() }
        synchronized(keyLock) {
            sequenceCache.get(fullKey)?.let { existing ->
                if (existing.frames.isNotEmpty() && existing.frames.none { it.bitmap.isRecycled }) {
                    return existing
                }
            }
            val meta = parseMetadata(bytes)
            val effectiveMaxEdge = if (meta != null && meta.frameCount > 0 && meta.width > 0 && meta.height > 0) {
                val cappedCount = meta.frameCount.coerceAtMost(MAX_DECODED_FRAMES)
                val maxPixelsPerFrame = (MAX_SINGLE_SEQUENCE_BYTES / (4L * cappedCount)).coerceAtLeast(160L * 160L)
                val rawMaxDim = maxOf(meta.width, meta.height)
                val aspectScale = sqrt(maxPixelsPerFrame.toDouble() / (meta.width.toDouble() * meta.height.toDouble()))
                val budgetEdge = (rawMaxDim * aspectScale).roundToInt().coerceIn(160, maxEdgePx.coerceAtLeast(160))
                val multiFrameCap = when {
                    meta.frameCount > 60 -> 420
                    meta.frameCount > 24 -> 540
                    else -> maxEdgePx
                }
                min(min(maxEdgePx, multiFrameCap), budgetEdge)
            } else {
                maxEdgePx
            }
            val decoded = decodeSequence(
                bytes = bytes,
                maxEdgePx = effectiveMaxEdge,
                onFirstFrameReady = { firstFrameSeq ->
                    latestSequenceByUri[cacheKey] = firstFrameSeq
                }
            ) ?: return null
            if (latestSequenceByUri.size > 6) {
                val keep = cacheKey
                latestSequenceByUri.keys.firstOrNull { it != keep }?.let { latestSequenceByUri.remove(it) }
            }
            latestSequenceByUri[cacheKey] = decoded
            if (decoded.totalByteSize < MAX_CACHE_BYTES) {
                sequenceCache.put(fullKey, decoded)
            }
            return decoded
        }
    }

    fun decodeSequence(
        bytes: ByteArray,
        maxEdgePx: Int,
        onFirstFrameReady: ((DecodedGifSequence) -> Unit)? = null
    ): DecodedGifSequence? {
        if (!isGifHeader(bytes)) return null
        val reader = ByteReader(bytes)
        reader.skip(6)
        if (reader.remaining() < 7) return null

        val canvasW = reader.readU16()
        val canvasH = reader.readU16()
        if (canvasW <= 0 || canvasH <= 0) return null
        if (canvasW.toLong() * canvasH.toLong() > 16_000_000L) return null

        val lsdPacked = reader.readU8()
        reader.readU8() // bgColorIndex
        reader.readU8() // pixelAspect

        val gct: IntArray? = if ((lsdPacked and 0x80) != 0) {
            val count = 1 shl ((lsdPacked and 0x07) + 1)
            readColorTable(reader, count)
        } else {
            null
        }

        val pixelCount = canvasW * canvasH
        var workPixels = IntArray(pixelCount)
        var prevPixels: IntArray? = null

        var prevDisposal = 0
        var prevX = 0
        var prevY = 0
        var prevW = 0
        var prevH = 0

        var pendingDisposal = 0
        var pendingHasTransparency = false
        var pendingTransparentIdx = 0
        var pendingDelayMs = 100L

        val frames = mutableListOf<GifDecodedFrame>()
        var accumMs = 0L
        var minDelayMs = Long.MAX_VALUE

        val maxDim = maxOf(canvasW, canvasH)
        val needDownscale = maxEdgePx in 1 until maxDim
        val targetW: Int
        val targetH: Int
        if (needDownscale) {
            val scale = maxEdgePx.toFloat() / maxDim.toFloat()
            targetW = (canvasW * scale).roundToInt().coerceAtLeast(1)
            targetH = (canvasH * scale).roundToInt().coerceAtLeast(1)
        } else {
            targetW = canvasW
            targetH = canvasH
        }
        val scratchBmp = if (needDownscale) {
            Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        } else null
        val srcRect = android.graphics.Rect(0, 0, canvasW, canvasH)
        val dstRect = android.graphics.Rect(0, 0, targetW, targetH)
        val filterPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        val scaleCanvas = if (needDownscale) android.graphics.Canvas() else null

        try {
            while (reader.remaining() > 0 && frames.size < MAX_DECODED_FRAMES) {
                when (reader.readU8()) {
                    0x3B -> break
                    0x21 -> {
                        if (reader.remaining() <= 0) break
                        val label = reader.readU8()
                        if (label == 0xF9 && reader.remaining() >= 5) {
                            val subSize = reader.readU8()
                            if (subSize >= 4 && reader.remaining() >= subSize) {
                                val gcePacked = reader.readU8()
                                pendingDisposal = (gcePacked ushr 2) and 0x07
                                pendingHasTransparency = (gcePacked and 0x01) != 0
                                val delayCs = reader.readU16()
                                pendingDelayMs = decodeDelayMs(delayCs)
                                pendingTransparentIdx = reader.readU8()
                                if (subSize > 4) reader.skip(subSize - 4)
                            } else {
                                reader.skip(subSize)
                            }
                            skipDataSubBlocks(reader)
                        } else {
                            skipDataSubBlocks(reader)
                        }
                    }
                    0x2C -> {
                        if (reader.remaining() < 9) break
                        val ix = reader.readU16()
                        val iy = reader.readU16()
                        val iw = reader.readU16()
                        val ih = reader.readU16()
                        val imgPacked = reader.readU8()
                        val hasLct = (imgPacked and 0x80) != 0
                        val interlaced = (imgPacked and 0x40) != 0
                        val lct = if (hasLct) {
                            val lctCount = 1 shl ((imgPacked and 0x07) + 1)
                            readColorTable(reader, lctCount)
                        } else {
                            null
                        }
                        val colorTable = lct ?: gct
                        if (reader.remaining() <= 0) break
                        val minCodeSize = reader.readU8()
                        val compressed = readAllSubBlocks(reader)

                        if (iw <= 0 || ih <= 0 || colorTable == null || minCodeSize !in 2..11) {
                            pendingDisposal = 0
                            pendingHasTransparency = false
                            pendingDelayMs = 100L
                            continue
                        }

                        // Apply previous frame disposal BEFORE rendering current frame
                        when (prevDisposal) {
                            2 -> {
                                val startX = prevX.coerceIn(0, canvasW)
                                val endX = (prevX + prevW).coerceIn(0, canvasW)
                                val startY = prevY.coerceIn(0, canvasH)
                                val endY = (prevY + prevH).coerceIn(0, canvasH)
                                for (row in startY until endY) {
                                    val rowOffset = row * canvasW
                                    for (col in startX until endX) {
                                        workPixels[rowOffset + col] = 0x00000000
                                    }
                                }
                            }
                            3 -> {
                                val saved = prevPixels
                                if (saved != null) {
                                    System.arraycopy(saved, 0, workPixels, 0, pixelCount)
                                } else {
                                    workPixels.fill(0x00000000)
                                }
                            }
                        }

                        // Save snapshot if the current frame specifies restore-to-previous (disposal == 3)
                        if (pendingDisposal == 3) {
                            if (prevPixels == null || prevPixels.size != pixelCount) {
                                prevPixels = workPixels.copyOf()
                            } else {
                                System.arraycopy(workPixels, 0, prevPixels, 0, pixelCount)
                            }
                        }

                        val indices = decodeLzwPixels(iw * ih, minCodeSize, compressed)
                        writeFramePixels(
                            dstPixels = workPixels,
                            canvasW = canvasW,
                            canvasH = canvasH,
                            ix = ix,
                            iy = iy,
                            iw = iw,
                            ih = ih,
                            interlaced = interlaced,
                            indices = indices,
                            colorTable = colorTable,
                            hasTransparency = pendingHasTransparency,
                            transparentIndex = pendingTransparentIdx
                        )

                        val finalBmp = if (scratchBmp != null && scaleCanvas != null) {
                            scratchBmp.setPixels(workPixels, 0, canvasW, 0, 0, canvasW, canvasH)
                            val scaled = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            scaleCanvas.setBitmap(scaled)
                            scaleCanvas.drawBitmap(scratchBmp, srcRect, dstRect, filterPaint)
                            scaled
                        } else {
                            Bitmap.createBitmap(workPixels, canvasW, canvasH, Bitmap.Config.ARGB_8888)
                        }
                        finalBmp.setHasAlpha(true)

                        val startMs = accumMs
                        val endMs = startMs + pendingDelayMs
                        val decodedFrame = GifDecodedFrame(finalBmp, startMs, endMs)
                        frames.add(decodedFrame)
                        if (frames.size == 1 && onFirstFrameReady != null) {
                            onFirstFrameReady(
                                DecodedGifSequence(
                                    width = finalBmp.width,
                                    height = finalBmp.height,
                                    totalDurationMs = pendingDelayMs.coerceAtLeast(16L),
                                    frames = listOf(decodedFrame),
                                    minFrameDelayMs = pendingDelayMs.coerceAtLeast(16L)
                                )
                            )
                        }
                        accumMs = endMs
                        if (pendingDelayMs < minDelayMs) {
                            minDelayMs = pendingDelayMs
                        }

                        prevDisposal = pendingDisposal
                        prevX = ix
                        prevY = iy
                        prevW = iw
                        prevH = ih

                        pendingDisposal = 0
                        pendingHasTransparency = false
                        pendingTransparentIdx = 0
                        pendingDelayMs = 100L
                    }
                    0x00 -> Unit
                    else -> break
                }
            }
        } finally {
            runCatching { scratchBmp?.recycle() }
        }

        if (frames.isEmpty()) return null
        return DecodedGifSequence(
            width = frames.first().bitmap.width,
            height = frames.first().bitmap.height,
            totalDurationMs = accumMs.coerceAtLeast(100L),
            frames = frames,
            minFrameDelayMs = minDelayMs.takeIf { it != Long.MAX_VALUE } ?: 100L
        )
    }

    private fun readColorTable(reader: ByteReader, count: Int): IntArray? {
        if (reader.remaining() < count * 3) return null
        val table = IntArray(count)
        for (i in 0 until count) {
            val r = reader.readU8()
            val g = reader.readU8()
            val b = reader.readU8()
            table[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return table
    }

    private fun skipDataSubBlocks(reader: ByteReader) {
        while (reader.remaining() > 0) {
            val size = reader.readU8()
            if (size <= 0) break
            reader.skip(size)
        }
    }

    private fun readAllSubBlocks(reader: ByteReader): ByteArray {
        val chunks = mutableListOf<ByteArray>()
        var total = 0
        while (reader.remaining() > 0) {
            val size = reader.readU8()
            if (size <= 0) break
            val available = min(size, reader.remaining())
            if (available > 0) {
                val slice = reader.readBytes(available)
                chunks.add(slice)
                total += available
            }
            if (available < size) break
        }
        if (chunks.size == 1) return chunks[0]
        val out = ByteArray(total)
        var offset = 0
        for (c in chunks) {
            System.arraycopy(c, 0, out, offset, c.size)
            offset += c.size
        }
        return out
    }

    private fun decodeLzwPixels(npix: Int, dataSize: Int, data: ByteArray): ByteArray {
        val pixels = ByteArray(npix)
        val clearCode = 1 shl dataSize
        val endOfInfo = clearCode + 1
        var available = clearCode + 2
        var oldCode = -1
        var codeSize = dataSize + 1
        var codeMask = (1 shl codeSize) - 1

        val prefix = IntArray(MAX_STACK_SIZE)
        val suffix = ByteArray(MAX_STACK_SIZE)
        val pixelStack = ByteArray(MAX_STACK_SIZE + 1)

        for (code in 0 until clearCode) {
            prefix[code] = 0
            suffix[code] = code.toByte()
        }

        var datum = 0
        var bits = 0
        var bytePos = 0
        var top = 0
        var first = 0
        var pi = 0

        while (pi < npix) {
            if (top == 0) {
                while (bits < codeSize) {
                    if (bytePos >= data.size) {
                        return pixels
                    }
                    datum += (data[bytePos].toInt() and 0xFF) shl bits
                    bits += 8
                    bytePos++
                }
                var code = datum and codeMask
                datum = datum ushr codeSize
                bits -= codeSize

                if (code > available || code == endOfInfo) {
                    break
                }
                if (code == clearCode) {
                    codeSize = dataSize + 1
                    codeMask = (1 shl codeSize) - 1
                    available = clearCode + 2
                    oldCode = -1
                    continue
                }
                if (oldCode == -1) {
                    pixelStack[top++] = suffix[code]
                    oldCode = code
                    first = code
                    continue
                }
                val inCode = code
                if (code == available) {
                    pixelStack[top++] = first.toByte()
                    code = oldCode
                }
                while (code > clearCode && top < MAX_STACK_SIZE) {
                    pixelStack[top++] = suffix[code]
                    code = prefix[code]
                }
                first = suffix[code].toInt() and 0xFF
                pixelStack[top++] = first.toByte()

                if (available < MAX_STACK_SIZE) {
                    prefix[available] = oldCode
                    suffix[available] = first.toByte()
                    available++
                    if ((available and codeMask) == 0 && available < MAX_STACK_SIZE) {
                        codeSize++
                        codeMask += available
                    }
                }
                oldCode = inCode
            }
            top--
            pixels[pi++] = pixelStack[top]
        }
        return pixels
    }

    private fun writeFramePixels(
        dstPixels: IntArray,
        canvasW: Int,
        canvasH: Int,
        ix: Int,
        iy: Int,
        iw: Int,
        ih: Int,
        interlaced: Boolean,
        indices: ByteArray,
        colorTable: IntArray,
        hasTransparency: Boolean,
        transparentIndex: Int
    ) {
        var pass = 1
        var inc = 8
        var iline = 0
        for (i in 0 until ih) {
            var line = i
            if (interlaced) {
                if (iline >= ih) {
                    pass++
                    when (pass) {
                        2 -> iline = 4
                        3 -> { iline = 2; inc = 4 }
                        4 -> { iline = 1; inc = 2 }
                    }
                }
                line = iline
                iline += inc
            }
            val dy = iy + line
            if (dy !in 0 until canvasH) continue
            val dstRowOffset = dy * canvasW
            val srcRowOffset = i * iw
            for (k in 0 until iw) {
                val dx = ix + k
                if (dx !in 0 until canvasW) continue
                val colorIdx = indices[srcRowOffset + k].toInt() and 0xFF
                if (hasTransparency && colorIdx == transparentIndex) continue
                if (colorIdx < colorTable.size) {
                    dstPixels[dstRowOffset + dx] = colorTable[colorIdx]
                }
            }
        }
    }

    private class ByteReader(private val data: ByteArray) {
        private var pos = 0

        fun remaining(): Int = (data.size - pos).coerceAtLeast(0)

        fun readU8(): Int {
            if (pos >= data.size) return 0
            return data[pos++].toInt() and 0xFF
        }

        fun readU16(): Int {
            val b0 = readU8()
            val b1 = readU8()
            return b0 or (b1 shl 8)
        }

        fun skip(count: Int) {
            pos = (pos + count.coerceAtLeast(0)).coerceAtMost(data.size)
        }

        fun readBytes(count: Int): ByteArray {
            val n = min(count.coerceAtLeast(0), remaining())
            val out = data.copyOfRange(pos, pos + n)
            pos += n
            return out
        }
    }
}
