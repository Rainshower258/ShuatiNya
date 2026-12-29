package com.example.english.ai.source

/** 预检闸门：只有通过才产出可发送给模型的文本；超限/异常绝不发起模型请求。 */
object SourceGate {
    sealed interface Decision {
        data class Reject(val reason: String) : Decision

        data class Ready(
            val text: String,
            val selection: String,
            val manifest: SourceDocumentManifest
        ) : Decision
    }

    fun decide(preflight: SourcePreflightResult): Decision {
        if (!preflight.accepted) return Decision.Reject(preflight.rejectedReason ?: "来源预检未通过")
        val manifest = preflight.manifest ?: return Decision.Reject("来源清单缺失")
        SourceTextBuilder.validationProblem(manifest)?.let { return Decision.Reject(it) }
        return Decision.Ready(
            text = manifest.promptText(),
            selection = SourceTextBuilder.selection(manifest),
            manifest = manifest
        )
    }
}
