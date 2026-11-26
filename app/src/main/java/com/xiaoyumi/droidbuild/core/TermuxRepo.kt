package com.xiaoyumi.droidbuild.core

import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R

import java.io.File
import java.util.ArrayDeque

/**
 * Minimal resolver over the Termux apt "Packages" index.
 *
 * The repository rotates package versions continuously, so file names cannot be hard-coded.
 * This fetches dists/stable/main/binary-aarch64/Packages once (cached on disk), then resolves a
 * requested package plus its transitive Depends into concrete .deb URLs.
 */
class TermuxRepo(private val cache: File, private val region: String = "us") {

    data class Entry(
        val name: String,
        val version: String,
        val filename: String,   // pool/main/a/aapt2/aapt2_16.0.0.4-4_aarch64.deb
        val depends: List<String>,
        val size: Long = 0L,      // exact byte size from the index, used to detect bad downloads
    )

    data class Resolution(val baseUrl: String, val packages: List<Entry>)

    private var index: Map<String, Entry>? = null
    private var chosenBase: String? = null

    @Synchronized
    fun loadIndex(onLog: (String) -> Unit): Map<String, Entry> {
        index?.let { return it }
        val cached = File(cache, "Packages-index.txt")
        // Reuse a cached index written today, otherwise fetch a fresh one.
        val fresh = cached.exists() &&
            (System.currentTimeMillis() - cached.lastModified()) < 12 * 60 * 60 * 1000

        if (!fresh) {
            var lastError: Throwable? = null
            for (base in ToolManifest.repoBases(region)) {
                try {
                    onLog(I18n.s(R.string.repo_index_fetching, base))
                    Downloader.download("$base/${ToolManifest.INDEX_PATH}", cached) { _, _, _ -> }
                    chosenBase = base
                    break
                } catch (t: Throwable) {
                    lastError = t
                    onLog(I18n.s(R.string.repo_index_next_mirror))
                }
            }
            if (chosenBase == null) throw lastError ?: IllegalStateException(I18n.s(R.string.repo_index_unavailable))
        }
        if (chosenBase == null) chosenBase = ToolManifest.repoBases(region).first()

        val parsed = parse(cached.readText())
        require(parsed.isNotEmpty()) { I18n.s(R.string.repo_index_invalid) }
        index = parsed
        return parsed
    }

    fun baseUrl(): String = chosenBase ?: ToolManifest.repoBases(region).first()

    /**
     * Drops the cached index and fetches it again. Termux deletes superseded .deb files from the
     * pool immediately, so a package resolved from a stale index 404s on every mirror until the
     * index is refreshed ("cmake 全部源都下载失败" is this case).
     */
    @Synchronized
    fun refreshIndex(onLog: (String) -> Unit): Map<String, Entry> {
        index = null
        chosenBase = null
        File(cache, "Packages-index.txt").delete()
        return loadIndex(onLog)
    }

    fun entry(name: String): Entry? = index?.get(name)

    /** Resolve [roots] plus all transitive dependencies into a de-duplicated install list. */
    fun resolve(roots: List<String>, onLog: (String) -> Unit): Resolution {
        var idx = loadIndex(onLog)
        // A package absent from the index may simply be newer than the cached snapshot.
        if (roots.any { it !in idx }) {
            onLog(I18n.s(R.string.repo_index_missing, roots.filter { it !in idx }.joinToString()))
            idx = refreshIndex(onLog)
        }
        val ordered = LinkedHashMap<String, Entry>()
        val queue = ArrayDeque<String>()
        roots.forEach { queue.add(it) }
        while (queue.isNotEmpty()) {
            val name = queue.poll()
            if (ordered.containsKey(name)) continue
            val entry = idx[name]
            if (entry == null) {
                onLog(I18n.s(R.string.repo_skip_missing_dep, name))
                continue
            }
            ordered[name] = entry
            entry.depends.forEach { queue.add(it) }
        }
        return Resolution(baseUrl(), ordered.values.toList())
    }

    fun url(entry: Entry) = "${baseUrl()}/${entry.filename}"

    private fun parse(text: String): Map<String, Entry> {
        val result = HashMap<String, Entry>()
        val stanzas = text.split("\n\n")
        for (st in stanzas) {
            var name = ""; var version = ""; var filename = ""; var depends = ""
            var size = 0L
            for (line in st.lineSequence()) {
                if (line.startsWith(" ")) continue          // continuation line
                val colon = line.indexOf(':') ; if (colon <= 0) continue
                val key = line.substring(0, colon).trim()
                val value = line.substring(colon + 1).trim()
                when (key) {
                    "Package" -> name = value
                    "Version" -> version = value
                    "Filename" -> filename = value
                    "Depends" -> depends = value
                    "Size" -> size = value.toLongOrNull() ?: 0L
                }
            }
            if (name.isNotEmpty() && filename.isNotEmpty()) {
                result[name] = Entry(name, version, filename, parseDepends(depends), size)
            }
            // A "Package:" re-declaration in the same block (rare) keeps the first entry.
        }
        return result
    }

    /** "libc++, libprotobuf (>= 1.2) | alt, fmt:any" -> ["libc++", "libprotobuf", "fmt"] */
    private fun parseDepends(raw: String): List<String> =
        raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { token ->
                // Take the first alternative, then drop version constraints / arch qualifiers.
                token.substringBefore('|').trim()
                    .substringBefore('(').trim()
                    .substringBefore(':').trim()
            }
            .filter { it.isNotEmpty() }
}
