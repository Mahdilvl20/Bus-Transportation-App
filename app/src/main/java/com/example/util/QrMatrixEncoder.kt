package com.example.util

/**
 * Pure-Kotlin ISO/IEC 18004 Byte-mode QR code encoder (Versions 1..10, ECC Level L).
 * Evaluates all 8 standard mask patterns to maximize module contrast for bus/metro
 * optical validators without external library bloat.
 */
object QrMatrixEncoder {

    data class QrMatrix(
        val version: Int,
        val size: Int,
        val modules: BooleanArray
    ) {
        fun isDark(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    // Max UTF-8 byte payload supported per version at ECC Level L (Versions 1..10)
    private val byteCapacitiesL = intArrayOf(0, 17, 32, 53, 78, 106, 134, 154, 192, 230, 271)

    // [totalCW, eccPerBlock, blocks1, dataPer1, blocks2, dataPer2]
    private val rsBlocksL = arrayOf(
        intArrayOf(),
        intArrayOf(26, 7, 1, 19, 0, 0),
        intArrayOf(44, 10, 1, 34, 0, 0),
        intArrayOf(70, 15, 1, 55, 0, 0),
        intArrayOf(100, 20, 1, 80, 0, 0),
        intArrayOf(134, 26, 1, 108, 0, 0),
        intArrayOf(172, 18, 2, 68, 0, 0),
        intArrayOf(196, 20, 2, 78, 0, 0),
        intArrayOf(242, 24, 2, 97, 0, 0),
        intArrayOf(292, 30, 2, 116, 0, 0),
        intArrayOf(346, 18, 2, 68, 2, 69)
    )

    private val alignmentCoords = arrayOf(
        intArrayOf(),
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50)
    )

    // 18-bit BCH Version Information for Versions 7..10
    private val versionInfoBits = mapOf(
        7 to 0x07C94,
        8 to 0x085BC,
        9 to 0x09A99,
        10 to 0x0A4D3
    )

    fun encode(payload: String): QrMatrix {
        val rawBytes = payload.toByteArray(Charsets.UTF_8)
        var version = 1
        while (version < 10 && rawBytes.size > byteCapacitiesL[version]) {
            version++
        }
        val bytes = if (rawBytes.size > byteCapacitiesL[version]) {
            rawBytes.copyOf(byteCapacitiesL[version])
        } else {
            rawBytes
        }

        val spec = rsBlocksL[version]
        val eccLen = spec[1]
        val blocks1 = spec[2]
        val data1 = spec[3]
        val blocks2 = spec[4]
        val data2 = spec[5]
        val dataCapacity = blocks1 * data1 + blocks2 * data2

        val bitBuffer = ArrayList<Int>(dataCapacity * 8)
        fun pushBits(value: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                bitBuffer.add((value ushr i) and 1)
            }
        }

        // Byte mode header + length indicator
        pushBits(0b0100, 4)
        pushBits(bytes.size, if (version >= 10) 16 else 8)
        for (b in bytes) pushBits(b.toInt() and 0xFF, 8)

        val remainingBits = dataCapacity * 8 - bitBuffer.size
        if (remainingBits > 0) pushBits(0, minOf(4, remainingBits))
        while (bitBuffer.size % 8 != 0) bitBuffer.add(0)

        var padToggle = 0
        while (bitBuffer.size < dataCapacity * 8) {
            pushBits(if (padToggle % 2 == 0) 0xEC else 0x11, 8)
            padToggle++
        }

        val dataCodewords = ByteArray(dataCapacity)
        for (i in bitBuffer.indices) {
            if (bitBuffer[i] == 1) {
                dataCodewords[i ushr 3] = (dataCodewords[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
            }
        }

        val blockCount = blocks1 + blocks2
        val dataBlocks = ArrayList<ByteArray>(blockCount)
        val eccBlocks = ArrayList<ByteArray>(blockCount)
        var offset = 0
        for (i in 0 until blockCount) {
            val len = if (i < blocks1) data1 else data2
            val block = dataCodewords.copyOfRange(offset, offset + len)
            offset += len
            dataBlocks.add(block)
            eccBlocks.add(computeReedSolomon(block, eccLen))
        }

        val interleaved = ArrayList<Int>(spec[0])
        val maxDataLen = maxOf(data1, data2)
        for (i in 0 until maxDataLen) {
            for (blk in dataBlocks) {
                if (i < blk.size) interleaved.add(blk[i].toInt() and 0xFF)
            }
        }
        for (i in 0 until eccLen) {
            for (ecc in eccBlocks) {
                interleaved.add(ecc[i].toInt() and 0xFF)
            }
        }

        val size = version * 4 + 17
        val baseModules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                val idx = y * size + x
                baseModules[idx] = dark
                isFunction[idx] = true
            }
        }

        fun drawFinder(startX: Int, startY: Int) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val dist = maxOf(kotlin.math.abs(dx - 3), kotlin.math.abs(dy - 3))
                    setFunction(startX + dx, startY + dy, dist != 2 && dist != 4)
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(size - 7, 0)
        drawFinder(0, size - 7)

        for (i in 8 until size - 8) {
            setFunction(i, 6, i % 2 == 0)
            setFunction(6, i, i % 2 == 0)
        }

        val coords = alignmentCoords[version]
        for (i in coords.indices) {
            for (j in coords.indices) {
                if ((i == 0 && j == 0) ||
                    (i == 0 && j == coords.lastIndex) ||
                    (i == coords.lastIndex && j == 0)
                ) continue
                val cx = coords[j]
                val cy = coords[i]
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        setFunction(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
                    }
                }
            }
        }

        for (i in 0 until 9) {
            if (i != 6) {
                setFunction(i, 8, false)
                setFunction(8, i, false)
            }
        }
        for (i in size - 8 until size) {
            setFunction(i, 8, false)
            setFunction(8, i, false)
        }
        setFunction(8, size - 8, true)

        versionInfoBits[version]?.let { verBits ->
            for (i in 0 until 18) {
                val dark = ((verBits ushr i) and 1) == 1
                val a = i / 3
                val b = i % 3
                setFunction(size - 11 + b, a, dark)
                setFunction(a, size - 11 + b, dark)
            }
        }

        // Zigzag data placement
        var bitIndex = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                for (j in 0 until 2) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        val dark = if (bitIndex < interleaved.size * 8) {
                            ((interleaved[bitIndex ushr 3] ushr (7 - (bitIndex and 7))) and 1) == 1
                        } else {
                            false
                        }
                        baseModules[idx] = dark
                        bitIndex++
                    }
                }
            }
            right -= 2
        }

        // Choose lowest-penalty mask among 0..7
        var bestModules = baseModules
        var bestPenalty = Int.MAX_VALUE
        for (mask in 0 until 8) {
            val candidate = baseModules.copyOf()
            applyMask(candidate, isFunction, size, mask)
            applyFormatBits(candidate, size, mask)
            val penalty = calculatePenalty(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestModules = candidate
            }
        }

        return QrMatrix(version = version, size = size, modules = bestModules)
    }

    private fun applyMask(modules: BooleanArray, isFunction: BooleanArray, size: Int, mask: Int) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunction[idx]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                    else -> false
                }
                if (invert) modules[idx] = !modules[idx]
            }
        }
    }

    private fun applyFormatBits(modules: BooleanArray, size: Int, mask: Int) {
        // ECC Level L = 01
        val data = (0b01 shl 3) or mask
        var rem = data shl 10
        for (i in 14 downTo 10) {
            if (((rem ushr i) and 1) == 1) rem = rem xor (0x537 shl (i - 10))
        }
        val format = ((data shl 10) or rem) xor 0x5412

        fun put(x: Int, y: Int, bitIndexFromLsb: Int) {
            modules[y * size + x] = ((format ushr bitIndexFromLsb) and 1) == 1
        }

        // Top-left copy (bit 14 MSB at (0, 8) .. bit 0 LSB at (8, 0))
        for (i in 0..5) put(i, 8, 14 - i)
        put(7, 8, 8)
        put(8, 8, 7)
        put(8, 7, 6)
        for (i in 9..14) put(8, 14 - i, 14 - i)

        // Split copy (bottom-left + top-right)
        for (i in 0..6) put(8, size - 1 - i, 14 - i)
        for (i in 7..14) put(size - 15 + i, 8, 14 - i)
    }

    private fun calculatePenalty(modules: BooleanArray, size: Int): Int {
        var penalty = 0
        // Rule 1: runs of 5+ same-color modules
        for (y in 0 until size) {
            var runColor = modules[y * size]
            var runLen = 1
            for (x in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty++
                } else {
                    runColor = c
                    runLen = 1
                }
            }
        }
        for (x in 0 until size) {
            var runColor = modules[x]
            var runLen = 1
            for (y in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty++
                } else {
                    runColor = c
                    runLen = 1
                }
            }
        }
        // Rule 2: 2x2 same-color blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y * size + x]
                if (c == modules[y * size + x + 1] &&
                    c == modules[(y + 1) * size + x] &&
                    c == modules[(y + 1) * size + x + 1]
                ) {
                    penalty += 3
                }
            }
        }
        return penalty
    }

    private fun gfMultiply(x: Int, y: Int): Int {
        var r = 0
        for (i in 7 downTo 0) {
            r = (r shl 1) xor ((r ushr 7) * 0x11D)
            if (((y ushr i) and 1) == 1) r = r xor x
        }
        return r
    }

    private fun rsDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMultiply(result[j], root)
                if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun computeReedSolomon(data: ByteArray, degree: Int): ByteArray {
        val div = rsDivisor(degree)
        val rem = IntArray(degree)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, degree - 1)
            rem[degree - 1] = 0
            for (i in 0 until degree) {
                rem[i] = rem[i] xor gfMultiply(div[i], factor)
            }
        }
        return ByteArray(degree) { i -> rem[i].toByte() }
    }
}
