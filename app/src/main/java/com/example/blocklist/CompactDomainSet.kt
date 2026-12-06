package com.example.blocklist

import com.example.data.model.DomainCategory

/**
 * Memory-efficient, slab-backed open-addressed domain hash set designed to hold 500,000+ domains
 * in ~15 MB RAM without per-domain String object overhead or GC pressure.
 * Supports O(label_count) subdomain matching with zero String allocations on lookup.
 */
class CompactDomainSet private constructor(
    private val slabs: Array<ByteArray>,
    private val buckets: IntArray,
    val size: Int
) {

    data class Match(val matchedRule: String, val category: DomainCategory)

    private val mask: Int = buckets.size - 1

    fun lookupExact(domain: String): DomainCategory? {
        if (size == 0 || domain.isEmpty()) return null
        return lookupRange(domain, 0, domain.length)
    }

    /**
     * Checks [domain] and all parent domains (e.g. a.b.ads.com -> a.b.ads.com, b.ads.com, ads.com)
     * returning the first matching rule and its category.
     */
    fun matchWithSubdomains(domain: String): Match? {
        if (size == 0 || domain.isEmpty()) return null
        var start = 0
        val len = domain.length
        while (start < len) {
            val dotIdx = domain.indexOf('.', start)
            if (dotIdx < 0) break // Do not match bare TLD alone
            val cat = lookupRange(domain, start, len)
            if (cat != null) {
                val matched = if (start == 0) domain else domain.substring(start)
                return Match(matched, cat)
            }
            start = dotIdx + 1
        }
        return null
    }

    private fun lookupRange(domain: String, start: Int, end: Int): DomainCategory? {
        val targetLen = end - start
        if (targetLen <= 0 || targetLen > 253) return null
        val hash = fnv1aRange(domain, start, end)
        var slot = hash and mask
        while (true) {
            val ptr = buckets[slot]
            if (ptr == 0) return null
            if (equalsEntry(ptr, domain, start, targetLen)) {
                val catOrdinal = readCategoryOrdinal(ptr)
                return DomainCategory.entries.getOrElse(catOrdinal) { DomainCategory.ADVERTISEMENT }
            }
            slot = (slot + 1) and mask
        }
    }

    private fun readCategoryOrdinal(ptr: Int): Int {
        val encoded = ptr - 1
        val slabIdx = encoded ushr SLAB_SHIFT
        val offset = encoded and SLAB_MASK
        return slabs[slabIdx][offset + 1].toInt() and 0xFF
    }

    private fun equalsEntry(ptr: Int, domain: String, start: Int, targetLen: Int): Boolean {
        val encoded = ptr - 1
        val slabIdx = encoded ushr SLAB_SHIFT
        val offset = encoded and SLAB_MASK
        val slab = slabs[slabIdx]
        val entryLen = slab[offset].toInt() and 0xFF
        if (entryLen != targetLen) return false
        val strStart = offset + 2
        for (i in 0 until targetLen) {
            val b = (slab[strStart + i].toInt() and 0xFF).toChar()
            if (b != domain[start + i]) return false
        }
        return true
    }

    class Builder(expectedSize: Int = 4096) {
        private val slabs = ArrayList<ByteArray>()
        private var currentSlab = ByteArray(SLAB_SIZE)
        private var currentOffset = 0
        private var buckets = IntArray(tableSizeFor(expectedSize))
        private var mask = buckets.size - 1
        private var threshold = (buckets.size * 0.65).toInt()
        var count = 0
            private set

        init {
            slabs.add(currentSlab)
        }

        fun add(domain: String, category: DomainCategory): Boolean {
            val len = domain.length
            if (len == 0 || len > 253) return false

            val hash = fnv1aRange(domain, 0, len)
            var slot = hash and mask
            while (true) {
                val ptr = buckets[slot]
                if (ptr == 0) break
                if (equalsEntryBuilder(ptr, domain, len)) {
                    return false // Already exists
                }
                slot = (slot + 1) and mask
            }

            val recordSize = 2 + len
            if (currentOffset + recordSize > SLAB_SIZE) {
                currentSlab = ByteArray(SLAB_SIZE)
                slabs.add(currentSlab)
                currentOffset = 0
            }
            val slabIdx = slabs.size - 1
            val writeOff = currentOffset
            currentSlab[writeOff] = len.toByte()
            currentSlab[writeOff + 1] = category.ordinal.toByte()
            for (i in 0 until len) {
                currentSlab[writeOff + 2 + i] = domain[i].code.toByte()
            }
            currentOffset += recordSize

            val ptr = ((slabIdx shl SLAB_SHIFT) or writeOff) + 1
            buckets[slot] = ptr
            count++
            if (count >= threshold) {
                rehash()
            }
            return true
        }

        private fun equalsEntryBuilder(ptr: Int, domain: String, len: Int): Boolean {
            val encoded = ptr - 1
            val slab = slabs[encoded ushr SLAB_SHIFT]
            val offset = encoded and SLAB_MASK
            val entryLen = slab[offset].toInt() and 0xFF
            if (entryLen != len) return false
            val strStart = offset + 2
            for (i in 0 until len) {
                if ((slab[strStart + i].toInt() and 0xFF).toChar() != domain[i]) return false
            }
            return true
        }

        private fun rehash() {
            val oldBuckets = buckets
            val newCap = oldBuckets.size shl 1
            val newBuckets = IntArray(newCap)
            val newMask = newCap - 1
            for (ptr in oldBuckets) {
                if (ptr == 0) continue
                val encoded = ptr - 1
                val slab = slabs[encoded ushr SLAB_SHIFT]
                val off = encoded and SLAB_MASK
                val len = slab[off].toInt() and 0xFF
                val hash = fnv1aSlab(slab, off + 2, len)
                var slot = hash and newMask
                while (newBuckets[slot] != 0) {
                    slot = (slot + 1) and newMask
                }
                newBuckets[slot] = ptr
            }
            buckets = newBuckets
            mask = newMask
            threshold = (newCap * 0.65).toInt()
        }

        fun build(): CompactDomainSet {
            return CompactDomainSet(
                slabs = slabs.toTypedArray(),
                buckets = buckets,
                size = count
            )
        }
    }

    companion object {
        private const val SLAB_SHIFT = 18 // 256 KB per slab
        private const val SLAB_SIZE = 1 shl SLAB_SHIFT
        private const val SLAB_MASK = SLAB_SIZE - 1

        val EMPTY = Builder(16).build()

        private fun tableSizeFor(expected: Int): Int {
            var cap = 16
            val target = (expected / 0.6).toInt().coerceAtLeast(16)
            while (cap < target && cap < (1 shl 24)) {
                cap = cap shl 1
            }
            return cap
        }

        private fun fnv1aRange(s: String, start: Int, end: Int): Int {
            var h = 0x811c9dc5.toInt()
            for (i in start until end) {
                h = h xor (s[i].code and 0xFF)
                h *= 0x01000193
            }
            // Mix bits
            h = h xor (h ushr 16)
            return h
        }

        private fun fnv1aSlab(slab: ByteArray, start: Int, len: Int): Int {
            var h = 0x811c9dc5.toInt()
            for (i in 0 until len) {
                h = h xor (slab[start + i].toInt() and 0xFF)
                h *= 0x01000193
            }
            h = h xor (h ushr 16)
            return h
        }
    }
}
