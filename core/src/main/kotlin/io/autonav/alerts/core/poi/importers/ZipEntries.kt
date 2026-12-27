// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0
// Joint co-developed by Damien Dye and AI assistants (Claude, Qwen3.5 4B)

package io.autonav.alerts.core.poi.importers

import java.io.File
import java.util.zip.ZipFile

/**
 * Reads every file in a zip via its **central directory** (java.util.zip.ZipFile).
 *
 * Don't use ZipInputStream for POI downloads: PocketGPSWorld's zips make the streaming reader stop
 * after the first entry (it returns only `_Need_Help.htm`), while the central directory lists all
 * five files. Nested zips are opened up to [maxDepth] levels. Entries with ".." are ignored
 * (zip-slip), and the total size is capped.
 *
 * This is the "never all in memory" rule of DESIGN.md §5.2 and §1.3 (Memory): the map handed
 * back reads each entry from disk when it is used and keeps nothing. Called by the app's
 * `PoiRepository` on IO for PGW downloads and picked zips; the phone's import dialog lists a
 * zip with [names] without inflating anything.
 */
object ZipEntries {
    /** 200 MB cap on the declared total and on any one entry's inflated size (§5.2, §5.8). */
    const val MAX_TOTAL_BYTES = 200L * 1024 * 1024

    /**
     * File name (without folders) → contents, in archive order. Nothing is read up front: each
     * file is read from the zip on disk when its value is used, and not kept, so a zip's icons,
     * readmes and other files never sit in memory together. Close it when done.
     */
    fun read(zip: File, maxDepth: Int = 2): Opened {
        val opened = Opened()
        try { index(zip, opened, 0, maxDepth, longArrayOf(0)) } catch (t: Throwable) { opened.close(); throw t }
        return opened
    }

    /** The open zip(s) behind [read]'s map. */
    /** Closing it closes the zip files and deletes any temp copies of nested zips. */
    class Opened internal constructor() : LazyBytes(LinkedHashMap()), java.io.Closeable {
        internal val zips = ArrayList<ZipFile>()
        internal val temps = ArrayList<File>()
        /** Two entries with one file name (in different folders) both stay: the later keeps its folder path. */
        internal fun put(name: String, path: String, load: () -> ByteArray) {
            var key = if (name in loaders) path.replace('\\', '/').trimStart('/') else name
            var n = 2
            while (key in loaders) key = "$name ($n)".also { n++ }
            loaders[key] = load
        }
        override fun close() {
            zips.forEach { runCatching { it.close() } }
            temps.forEach { it.delete() }
        }
    }

    /** Walks the central directory, registering a loader per entry; [total] carries the running declared size. */
    private fun index(zip: File, out: Opened, depth: Int, maxDepth: Int, total: LongArray) {
        val zf = ZipFile(zip).also { out.zips += it }
        val entries = zf.entries()
        while (entries.hasMoreElements()) {
            val e = entries.nextElement()
            if (e.isDirectory || e.name.contains("..")) continue
            total[0] += e.size.coerceAtLeast(0)
            check(total[0] <= MAX_TOTAL_BYTES) { "Zip too large" }
            val name = e.name.substringAfterLast('/').substringAfterLast('\\')
            if (name.lowercase().endsWith(".zip") && depth < maxDepth) {
                // A nested zip is copied to a temp file (streamed) so its own directory can be read.
                val tmp = File.createTempFile("nested", ".zip").also { out.temps += it }
                zf.getInputStream(e).use { i -> tmp.outputStream().use { i.copyTo(it) } }
                index(tmp, out, depth + 1, maxDepth, total)
            } else {
                out.put(name, e.name) { zf.getInputStream(e).use { capped(it, e.size) } }
            }
        }
    }

    /** Reads an entry, refusing one that inflates past [MAX_TOTAL_BYTES] whatever its header says. */
    private fun capped(i: java.io.InputStream, declared: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(declared.coerceIn(0, 1L shl 20).toInt())
        val buf = ByteArray(1 shl 16)
        var n = 0L
        while (true) {
            val k = i.read(buf); if (k < 0) break
            n += k; check(n <= MAX_TOTAL_BYTES) { "Zip too large" }
            out.write(buf, 0, k)
        }
        return out.toByteArray()
    }

    /** Names of the files in a zip (and nested zips), from the directory only: nothing is inflated. */
    fun names(zip: File, maxDepth: Int = 2): List<String> = read(zip, maxDepth).use { it.keys.toList() }

    private val PGW_FILE = Regex("""^pocketgps_[a-z]+_([a-z0-9]+)\.txt$""", RegexOption.IGNORE_CASE)

    /**
     * PGW camera files keyed by type stem, e.g. "gatso", "mobile", "redlight", "specs", "pmobile"
     * (consolidated by type) or "sc" (single file). Licence/Release/help files are left out.
     */
    fun pgwTypeFiles(entries: Map<String, ByteArray>): Map<String, ByteArray> = LazyBytes.select(entries) { name ->
        PGW_FILE.matchEntire(name)?.groupValues?.get(1)?.lowercase()?.takeIf {
            val bytes = entries.getValue(name)
            IgoTxtImporter().sniff(String(bytes, 0, minOf(200, bytes.size), Charsets.ISO_8859_1))
        }
    }
}

/**
 * A map whose values are read when used (each time) and not kept: see [ZipEntries.read]. Reading
 * a value twice reads the zip twice; callers that need the bytes more than once hold them
 * themselves, briefly. [keys], [size] and [containsKey] never touch the data.
 */
open class LazyBytes(protected val loaders: LinkedHashMap<String, () -> ByteArray>) : AbstractMap<String, ByteArray>() {
    companion object {
        /**
         * The entries of [entries] that [keyOf] gives a key, under that key, in [entries]' order and
         * still lazy: a value is read from [entries] each time it is used. A later entry with the
         * same key replaces the earlier one's loader in its place.
         */
        fun select(entries: Map<String, ByteArray>, keyOf: (name: String) -> String?): LazyBytes =
            LazyBytes(LinkedHashMap<String, () -> ByteArray>().apply {
                for (name in entries.keys) keyOf(name)?.let { put(it) { entries.getValue(name) } }
            })
    }

    override val keys: Set<String> get() = loaders.keys
    override val size: Int get() = loaders.size
    override fun containsKey(key: String): Boolean = key in loaders
    override fun get(key: String): ByteArray? = loaders[key]?.invoke()
    override val entries: Set<Map.Entry<String, ByteArray>>
        get() = object : AbstractSet<Map.Entry<String, ByteArray>>() {
            override val size: Int get() = loaders.size
            override fun iterator(): Iterator<Map.Entry<String, ByteArray>> = loaders.entries.asSequence().map { (k, load) ->
                object : Map.Entry<String, ByteArray> {
                    override val key = k
                    override val value: ByteArray get() = load()
                }
            }.iterator()
        }
}
