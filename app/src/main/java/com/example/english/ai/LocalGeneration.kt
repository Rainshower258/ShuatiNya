package com.example.english.ai

import android.content.Context
import com.example.english.ai.source.*
import android.util.AtomicFile
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.time.Instant
import java.util.UUID

object LocalJobs {
    private fun file(context: Context, id: String): File {
        require(id.matches(Regex("[a-zA-Z0-9-]{1,80}")))
        val directory = File(context.noBackupFilesDir, "generation-jobs")
        directory.mkdirs()
        return File(directory, "$id.json")
    }

    @Synchronized
    fun read(context: Context, id: String): JSONObject {
        val text = AtomicFile(file(context, id)).openRead().bufferedReader().use { it.readText() }
        return JSONObject(text)
    }

    @Synchronized
    fun save(context: Context, id: String, value: JSONObject, create: Boolean = false) {
        val destination = file(context, id)
        check(create || destination.exists()) { "任务已被清除" }
        val atomic = AtomicFile(destination)
        val output = atomic.startWrite()
        try {
            output.write(value.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }

    @Synchronized fun remove(context: Context, id: String) {
        val f = file(context, id)
        AtomicFile(f).delete()
        check(!f.exists()) { "任务清理失败" }
    }

    fun create(
        context: Context, text: String, mode: String, count: Int, deckId: Long,
        manifest: SourceDocumentManifest?
    ): String {
        require(text.isNotBlank() && text.length <= SourceLimits.MAX_TEXT_CHARS)
        require(count in 1..30 && mode in listOf("extract", "generate"))
        require(manifest == null || (manifest.promptText() == text && manifest.blocks.all { it.clean }))
        val id = UUID.randomUUID().toString()
        val settings = ApiSettings(context)
        val job = JSONObject()
            .put("id", id).put("deck_id", deckId)
            .put("manifest", manifest?.let(SourceManifestJson::toJson))
            .put("text", text).put("mode", mode).put("count", count)
            .put("state", "queued").put("message", "等待任务启动")
            .put("created_at", Instant.now().toString()).put("checkpoint", JSONObject())
            .put("deadline", System.currentTimeMillis() + 600_000)
            .put("model", settings.model).put("base_url", settings.baseUrl)
        save(context, id, job, create = true)
        enqueue(context, id)
        return id
    }

    fun enqueue(context: Context, id: String) {
        val work = OneTimeWorkRequestBuilder<TextGenerationWorker>()
            .setInputData(workDataOf("job_id" to id))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("nya-text-$id", ExistingWorkPolicy.KEEP, work)
    }
}

class TextGenerationWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val id=inputData.getString("job_id") ?: return@withContext Result.failure()
        val job = try { LocalJobs.read(applicationContext,id) }
        catch (_: java.io.FileNotFoundException) { return@withContext Result.failure() }
        try {
            val settings=ApiSettings(applicationContext)

            check(job.optString("model")==settings.model && job.optString("base_url")==settings.baseUrl) { "API 配置已改变，请重新生成任务" }
            val client=DirectModelClient(settings)
            val checkpoint=job.getJSONObject("checkpoint")
            val input=JSONObject().put("text",job.getString("text")).put("mode",job.getString("mode")).put("count",job.getInt("count"))
            val manifest = SourceEvidence.manifest(job)
            if (manifest.inputType != SourceInputType.TEXT) {
                input.put("blocks", SourceManifestJson.blocksToJsonArray(manifest.blocks))
            }
            suspend fun step(key:String,message:String,prompt:String,data:JSONObject,maxTokens:Int):JSONObject {
                checkpoint.optJSONObject(key)?.let { return it }
                job.put("state","running").put("message",message);LocalJobs.save(applicationContext,id,job)
                val remaining=job.getLong("deadline")-System.currentTimeMillis()
                check(remaining>0) { "任务已超过10分钟，请重新生成" }
                val result=kotlinx.coroutines.withTimeout(remaining) { client.ask(prompt,data,maxTokens) }
                checkpoint.put(key,result);LocalJobs.save(applicationContext,id,job);return result
            }
            val plan=if(job.getString("mode")=="generate") step("plan","正在规划知识点…",ModelPrompts.PLAN,input,1200) else JSONObject().put("goals",JSONArray())
            val prompt = (if (job.getString("mode")=="extract") ModelPrompts.EXTRACT else ModelPrompts.GENERATE) +
                (if (input.has("blocks")) "逐题给出引用所在的 block_id。题干和答案须来自同题同块。" else "")
            val raw=step("candidates","正在整理候选题…",prompt,JSONObject(input.toString()).put("blueprint",plan),8000)
            val questions=try { normalize(id,job,raw,plan) } catch(e:Exception) {
                checkpoint.remove("candidates");checkpoint.remove("review");LocalJobs.save(applicationContext,id,job);throw e
            }
            val review=try { step("review","正在核对答案和出处…",ModelPrompts.REVIEW,JSONObject(input.toString()).put("questions",questions),4000) }
            catch (e: CancellationException) { throw e }
            catch (e: ModelCallException) { JSONObject().put("reviews", JSONArray()).put("unavailable",true) }
            applyReview(questions,review,settings.model)
            val result = JSONObject()
                .put("bank", JSONObject()
                .put("schema_version", 1)
                .put("batch_id", id)
                .put("mode", job.getString("mode"))
                .put("questions", questions)
                .put("minimum_ready", 1))
                .put("blueprint", plan)
                .put("review", review)
                .put("model", settings.model)
                .put("prompt_version", "mobile-text-v1")
                .put("source_text", job.getString("text"))
                .put("human_reviewed", 0)
                .put("semantic_accuracy_verified", false)
            result.put("source_manifest", SourceManifestJson.toJson(manifest))
            result.put("extraction", JSONObject()
                .put("schema_version", 1)
                .put("batch_id", id)
                .put("blocks", SourceManifestJson.blocksToJsonArray(manifest.blocks)))
            result.put("run_manifest", JSONObject()
                .put("batch_id", id)
                .put("model", settings.model)
                .put("prompt_version", "mobile-text-v1")
                .put("created_at", job.getString("created_at"))
                .put("finished_at", Instant.now().toString())
                .put("usage", JSONObject()
                .put("plan", plan.optJSONObject("_usage"))
                .put("generation", raw.optJSONObject("_usage"))
                .put("review", review.optJSONObject("_usage")))
                .put("cost", JSONObject.NULL))
            val ready = (0 until questions.length()).count { questions.getJSONObject(it).getString("status")=="ready" }
            result.put("quality_report", JSONObject()
                .put("ready", ready)
                .put("needs_review", questions.length()-ready)
                .put("human_reviewed", 0)
                .put("semantic_accuracy_verified", false))
            job.put("state","completed").put("message","候选题已生成").put("result",result).put("finished_at",Instant.now().toString())
            LocalJobs.save(applicationContext,id,job)
            Result.success()
        } catch(e:kotlinx.coroutines.TimeoutCancellationException) {
            job.put("state","failed").put("message","任务超过10分钟，请重新生成");LocalJobs.save(applicationContext,id,job);Result.failure()
        } catch(e:CancellationException) { throw e
        } catch(e:Exception) {
            val retry=e is ModelCallException && e.retryable && runAttemptCount<2
            job.put("state",if(retry) "queued" else "failed").put("message",if(retry) "连接暂不可用，将自动重试" else (e.message?:"生成失败"))
            LocalJobs.save(applicationContext,id,job)
            if(retry) Result.retry() else Result.failure()
        }
    }
    companion object {
        private val checks=listOf("answer_correct","source_support","unambiguous","distractors","explanation")
        fun normalize(id: String, job: JSONObject, raw: JSONObject, plan: JSONObject): JSONArray =
            CandidateMapper.normalize(id, job, raw, plan)

        private fun issue(code: String, reason: String) = JSONObject()
            .put("code", code).put("severity", "blocker").put("reason", reason)
        fun applyReview(questions: JSONArray, review: JSONObject, model: String) {
            val reviews = review.optJSONArray("reviews") ?: JSONArray()
            val rows = (0 until reviews.length()).mapNotNull { reviews.optJSONObject(it) }
                .groupBy { it.optString("id") }
            for (i in 0 until questions.length()) {
                val q = questions.getJSONObject(i)
                val id = q.getString("id")
                val shortId = "q" + id.substringAfterLast("-q")
                val matches = rows[id].orEmpty() + rows[shortId].orEmpty()
                val record = matches.singleOrNull() ?: JSONObject()
                val verdicts = JSONObject()
                for (key in checks) {
                    verdicts.put(key, record.optJSONObject("checks")?.optString(key, "not_run") ?: "not_run")
                }
                val issues = q.getJSONArray("issues")
                com.example.english.data.parser.CandidateValidation.problem(q)?.let {
                    issues.put(issue("structure_invalid", it))
                }
                val evidence = record.opt("evidence") as? String ?: ""
                val audit = JSONObject()
                    .put("revision", 1).put("method", "model").put("reviewer", model)
                    .put("reviewed_at", Instant.now().toString())
                    .put("checks", verdicts).put("evidence", evidence)
                q.put("audit", audit)
                val passed = checks.all { verdicts.optString(it) == "pass" }
                if (passed && issues.length() == 0 && evidence.isNotBlank()) {
                    q.put("status", "ready")
                } else {
                    q.put("status", "needs_review")
                    issues.put(issue("review_required", "需要核对修改"))
                }
            }
        }
    }
}
