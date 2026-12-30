package com.example.data.orion

/**
 * Addressing for the Orion data plane (schema 3).
 *
 * Adapted directly from RookieEnough/Orion-Store (`com.orion.store.data.OrionDataPlane`).
 * Every path is computed from a key with FNV-1a/64, so a lookup never needs an
 * index fetch. The algorithm matches `shard_path()` in Orion-Data's `scripts/orion_data.py`.
 *
 * Kotlin `Long` arithmetic wraps on overflow, which is exactly what FNV-1a needs.
 */
object OrionDataPlane {
    private val HEX = "0123456789abcdef".toCharArray()

    fun fnv1a64(key: String): Long {
        var h = -3750763034362895579L // 0xCBF29CE484222325 as signed Long
        for (byte in key.toByteArray(Charsets.UTF_8)) {
            h = h xor (byte.toLong() and 0xFFL)
            h *= 0x100000001B3L // 0x100000001B3
        }
        return h
    }

    /** The `releases/<h1>/<h2>.json` bucket a repository key lives in. */
    fun shardOf(key: String): Pair<String, String> {
        val h = fnv1a64(key.trim().trim('/').lowercase())
        return hex2(h) to hex2(h ushr 8)
    }

    fun shardUrl(dataBase: String, repoSlug: String): String {
        val (h1, h2) = shardOf(repoSlug)
        return "${dataBase.trimEnd('/')}/releases/$h1/$h2.json"
    }

    private fun hex2(bits: Long): String {
        val v = (bits and 0xFFL).toInt()
        return "${HEX[v ushr 4]}${HEX[v and 0x0F]}"
    }
}
