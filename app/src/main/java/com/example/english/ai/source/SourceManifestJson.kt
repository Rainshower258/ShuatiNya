package com.example.english.ai.source

import org.json.JSONArray
import org.json.JSONObject

/** 来源清单持久化（任务私有目录 / 草稿）。仅在 Android 运行期使用。 */
object SourceManifestJson {
    fun toJson(manifest: SourceDocumentManifest): JSONObject = JSONObject()
        .put("source_id", manifest.sourceId)
        .put("input_type", manifest.inputType)
        .put("sha256", manifest.sha256)
        .put("total_pages", manifest.totalPages)
        .put("selected_pages", JSONArray(manifest.selectedPages))
        .put("image_order", JSONArray(manifest.imageOrder))
        .put("blocks", JSONArray(manifest.blocks.map { blockToJson(it) }))
        .put("page_issues", JSONArray(manifest.pageIssues.map { issue ->
            JSONObject().put("page", issue.page).put("quality", issue.quality)
                .put("issues", JSONArray(issue.issues))
        }))
        .put("rejected_reason", manifest.rejectedReason ?: JSONObject.NULL)

    fun fromJson(json: JSONObject): SourceDocumentManifest {
        val blocksJson = json.optJSONArray("blocks") ?: JSONArray()
        val blocks = (0 until blocksJson.length()).mapNotNull { i ->
            blocksJson.optJSONObject(i)?.let { blockFromJson(it, json.optString("source_id")) }
        }
        val pages = json.optJSONArray("selected_pages")
        val images = json.optJSONArray("image_order")
        val issuesJson = json.optJSONArray("page_issues") ?: JSONArray()
        return SourceDocumentManifest(
            sourceId = json.optString("source_id"),
            inputType = json.optString("input_type", SourceInputType.TEXT),
            sha256 = json.optString("sha256"),
            totalPages = json.optInt("total_pages", 0),
            selectedPages = pages?.let { arr -> (0 until arr.length()).map { arr.optInt(it) } } ?: emptyList(),
            imageOrder = images?.let { arr -> (0 until arr.length()).map { arr.optInt(it) } } ?: emptyList(),
            blocks = blocks,
            pageIssues = (0 until issuesJson.length()).mapNotNull { i ->
                issuesJson.optJSONObject(i)?.let { o ->
                    val list = o.optJSONArray("issues") ?: JSONArray()
                    SourcePageIssue(
                        page = o.optInt("page"),
                        quality = o.optString("quality", SourceQuality.PARTIAL),
                        issues = (0 until list.length()).map { list.optString(it) }
                    )
                }
            },
            rejectedReason = json.optString("rejected_reason").takeIf {
                it.isNotBlank() && !json.isNull("rejected_reason")
            }
        )
    }

    fun blockToJson(block: SourceBlock): JSONObject = JSONObject()
        .put("block_id", block.blockId)
        .put("source_id", block.sourceId)
        .put("page", block.page ?: JSONObject.NULL)
        .put("text", block.text)
        .put("quality", block.quality)
        .put("issues", JSONArray(block.issues))
        .put("revised_from", block.revisedFrom ?: JSONObject.NULL)
        .put("original_text", block.originalText)
        .put("original_quality", block.originalQuality)

    fun blockFromJson(json: JSONObject, sourceIdFallback: String): SourceBlock {
        val issues = json.optJSONArray("issues") ?: JSONArray()
        return SourceBlock(
            blockId = json.optString("block_id"),
            sourceId = json.optString("source_id", sourceIdFallback),
            page = if (json.isNull("page")) null else json.optInt("page").takeIf { json.has("page") },
            text = json.optString("text"),
            quality = json.optString("quality", SourceQuality.CLEAN),
            issues = (0 until issues.length()).map { issues.optString(it) },
            originalText = json.opt("original_text") as? String,
            originalQuality = json.opt("original_quality") as? String,
            revisedFrom = json.optString("revised_from").takeIf {
                it.isNotBlank() && !json.isNull("revised_from")
            }
        )
    }

    fun blocksToJsonArray(blocks: List<SourceBlock>): JSONArray =
        JSONArray(blocks.map { blockToJson(it) })

    fun blocksFromJsonArray(array: JSONArray?, fallbackSourceId: String): List<SourceBlock> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let { blockFromJson(it, fallbackSourceId) }
        }
    }
}
