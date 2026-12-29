package com.example.english.ai.source

import org.json.JSONObject
import org.json.JSONArray

object SourceEvidence {
    // Multiple notations occur in Chinese worksheets, often with no question mark.
    private val boundary = Regex(
        """(?m)^[ \t]*(?:</?Q>|题型\s*[:：]|题目\s*[:：]|第?\d+[.、．题)）]|[（(]\s*[一二三四五六七八九十百\d]+\s*[）)]|[①-⑳])"""
    )
    private val option = Regex("""(?m)(?:^|\s+)(?:选项\s*)?([A-D])(?:[.、．:：)）]\s*|\s+)""")
    private val answerLabel = Regex("""(?:正确答案|参考答案|答案)\s*[:：]""")

    fun manifest(job: JSONObject): SourceDocumentManifest {
        val text = job.getString("text")
        job.optJSONObject("manifest")?.let {
            val manifest = SourceManifestJson.fromJson(it)
            require(manifest.promptText() == text) { "文本已变化，请重新确认各页" }
            return manifest
        }
        val id = job.optString("id", "text")
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        return SourceDocumentManifest(id, SourceInputType.TEXT, hash, 0, emptyList(), emptyList(),
            listOf(SourceBlock("b1", id, null, text)))
    }

    data class ExtractedUnit(val body: String, val markedAnswer: String?)

    /** Isolate a single source question before looking for its answer or options. */
    fun unit(block: String, stem: String): ExtractedUnit? {
        if (stem.isBlank()) return null
        val start = block.indexOf(stem)
        if (start < 0 || start != block.lastIndexOf(stem)) return null
        val after = block.substring(start + stem.length)
        val local = after.take(boundary.find(after)?.range?.first ?: after.length)
        val markers = answerLabel.findAll(local).toList()
        if (markers.size > 1) return null
        val marker = markers.singleOrNull()?.range?.first
        val body = local.take(marker ?: local.length).trim()
        val answer = marker?.let { local.substring(it).lineSequence().first().trim() }
        return ExtractedUnit(body, answer)
    }

    /** Compare the complete set, order, labels and text. Ambiguous layouts require manual review. */
    fun matchesOptions(unit: ExtractedUnit, options: JSONArray): Boolean {
        if (options.length() == 0) return unit.body.isBlank()
        val labels = option.findAll(unit.body).toList()
        if (labels.size != options.length() || labels.first().range.first != 0) return false
        return labels.withIndex().all { (i, match) ->
            val end = labels.getOrNull(i + 1)?.range?.first ?: unit.body.length
            val expected = unit.body.substring(match.range.last + 1, end).trim()
            val item = options.getJSONObject(i)
            match.groupValues[1] == item.optString("id") && expected.isNotBlank() &&
                expected == item.optString("text").trim()
        }
    }

    fun bind(q: JSONObject, manifest: SourceDocumentManifest, quote: String, extract: Boolean): SourceBlock? {
        val blockId = (q.opt("block_id") as? String)?.takeIf(String::isNotBlank)
        val resolved = SourceIndex.resolve(manifest.blocks, blockId, quote)
        val block = manifest.blocks.singleOrNull { it.blockId == resolved.ref?.blockId }
        val stem = q.optString("stem").trim()
        val sameStem = !extract || (stem.isNotEmpty() && block != null && block.text.contains(stem) &&
            (quote.contains(stem) || stem.contains(quote)))
        val verified = resolved.verified && block?.clean == true && sameStem
        val source = JSONObject().put("source_id", manifest.sourceId)
            .put("input_type", manifest.inputType).put("sha256", manifest.sha256)
            .put("block_id", block?.blockId ?: "").put("page", block?.page ?: JSONObject.NULL)
            .put("quality", block?.quality ?: "unresolved").put("quote", quote)
            .put("revised_from", block?.revisedFrom ?: JSONObject.NULL)
        q.put("sources", JSONArray().put(source)).put("source_verified", verified)
        return block.takeIf { verified }
    }
}
