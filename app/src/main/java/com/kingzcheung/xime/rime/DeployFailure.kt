package com.kingzcheung.xime.rime

import org.json.JSONArray
import org.json.JSONObject

/** 一个方案没编译出来的原因。数据层只说是什么，界面在 `DeployFailureStrings` 里按资源说。 */
sealed interface SchemaDeployProblem {
    /** 这台设备上没有这个方案的文件，要重新导入。 */
    data object SchemaFileMissing : SchemaDeployProblem
    data object NotCompiled : SchemaDeployProblem
    data object NoTranslator : SchemaDeployProblem
    data object NoDictionary : SchemaDeployProblem
    /** 词库或拼写索引没写出来。 */
    data class MissingArtifact(val name: String) : SchemaDeployProblem
    /** 编译出来了，却不在引擎的方案列表里。 */
    data object NotInSchemaList : SchemaDeployProblem

    fun toJson(): JSONObject = when (this) {
        SchemaFileMissing -> JSONObject().put(REASON, "SCHEMA_FILE_MISSING")
        NotCompiled -> JSONObject().put(REASON, "NOT_COMPILED")
        NoTranslator -> JSONObject().put(REASON, "NO_TRANSLATOR")
        NoDictionary -> JSONObject().put(REASON, "NO_DICTIONARY")
        NotInSchemaList -> JSONObject().put(REASON, "NOT_IN_SCHEMA_LIST")
        is MissingArtifact -> JSONObject().put(REASON, "MISSING_ARTIFACT").put("artifact", name)
    }

    companion object {
        private const val REASON = "reason"

        fun parse(json: JSONObject): SchemaDeployProblem? = when (json.optString(REASON)) {
            "SCHEMA_FILE_MISSING" -> SchemaFileMissing
            "NOT_COMPILED" -> NotCompiled
            "NO_TRANSLATOR" -> NoTranslator
            "NO_DICTIONARY" -> NoDictionary
            "NOT_IN_SCHEMA_LIST" -> NotInSchemaList
            "MISSING_ARTIFACT" -> json.optString("artifact").takeIf { it.isNotEmpty() }?.let(::MissingArtifact)
            else -> null
        }
    }
}

/** 部署没生效的方案：id、显示名和原因。显示名是数据，坏的这一刻记下来，之后换语言也照资源说。 */
data class BrokenSchema(val id: String, val name: String, val problem: SchemaDeployProblem)

/**
 * 一次部署的结论：整个部署没过，或个别方案没生效。数据层只说是什么、涉及谁，文字在
 * `DeployFailureStrings` 里按资源拼；[freeMb] 是剩余空间不足时的 MB，[detail] 是排错原文。
 * 存进 SharedPreferences 的是 JSON，所以换语言后提示跟着新语言走。
 */
data class DeployFailure(
    val headline: Headline,
    val schemas: List<BrokenSchema> = emptyList(),
    val advice: Advice? = null,
    val freeMb: Long? = null,
    val detail: String? = null,
) {
    enum class Headline {
        NO_ENABLED_SCHEMA,
        SESSION_NOT_READY,
        ENGINE_NOT_INITIALIZED,
        COMPILE_INCOMPLETE,
        /** 一个能用的方案都没有。 */
        SCHEMAS_UNUSABLE,
        /** 个别方案没生效，键盘还能用。 */
        SCHEMAS_PARTIAL,
        /** 意外异常。 */
        ERROR,
        /** 清理损坏的编译产物失败。 */
        DELETE_ARTIFACT_FAILED,
    }

    /** 用户接下来能在「已安装的方案」里做什么。 */
    enum class Advice { REDEPLOY, DISABLE }

    fun toJson(): String = JSONObject().apply {
        put("headline", headline.name)
        if (schemas.isNotEmpty()) put("schemas", JSONArray().apply {
            schemas.forEach { schema ->
                put(JSONObject().put("id", schema.id).put("name", schema.name).put("problem", schema.problem.toJson()))
            }
        })
        advice?.let { put("advice", it.name) }
        freeMb?.let { put("freeMb", it) }
        detail?.let { put("detail", it) }
    }.toString()

    companion object {
        fun parse(text: String): DeployFailure? = runCatching {
            if (text.isBlank()) return null
            val json = JSONObject(text)
            val headline = Headline.valueOf(json.getString("headline"))
            val schemas = json.optJSONArray("schemas")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    val problem = item.optJSONObject("problem")?.let(SchemaDeployProblem::parse)
                        ?: return@mapNotNull null
                    BrokenSchema(item.getString("id"), item.optString("name"), problem)
                }
            }.orEmpty()
            DeployFailure(
                headline = headline,
                schemas = schemas,
                advice = json.optString("advice").takeIf { it.isNotEmpty() }?.let(Advice::valueOf),
                freeMb = if (json.has("freeMb")) json.getLong("freeMb") else null,
                detail = json.optString("detail").takeIf { it.isNotEmpty() },
            )
        }.getOrNull()
    }
}

/** 带 [DeployFailure] 抛出：调用方 catch 到它就用里面的原因，不再自己拼一句。 */
class DeployFailureException(val failure: DeployFailure) : Exception(failure.headline.name)
