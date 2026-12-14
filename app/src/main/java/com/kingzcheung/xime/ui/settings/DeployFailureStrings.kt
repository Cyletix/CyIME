package com.kingzcheung.xime.ui.settings

import android.content.Context
import com.kingzcheung.xime.R
import com.kingzcheung.xime.rime.DeployFailure
import com.kingzcheung.xime.rime.SchemaDeployProblem

/**
 * 部署失败的原因（Batch 8F1）：数据层给 [DeployFailure]，这里按资源拼。
 * 方案名、方案 id、缺的文件名、剩余 MB 都是参数；换语言后同一个失败换一种说法。
 * 原因、建议、空间不足各占一行，长句在设置页和 Toast 里都读得完。
 */
internal fun deployFailureText(context: Context, failure: DeployFailure): String = buildList {
    add(when (failure.headline) {
        DeployFailure.Headline.NO_ENABLED_SCHEMA -> context.getString(R.string.settings_misc_deploy_failed_no_schema)
        DeployFailure.Headline.SESSION_NOT_READY -> context.getString(R.string.settings_misc_deploy_failed_no_session)
        DeployFailure.Headline.ENGINE_NOT_INITIALIZED -> context.getString(R.string.settings_misc_deploy_failed_engine)
        DeployFailure.Headline.COMPILE_INCOMPLETE -> context.getString(R.string.settings_misc_deploy_failed_compile)
        DeployFailure.Headline.SCHEMAS_UNUSABLE ->
            context.getString(R.string.settings_misc_deploy_failed_schemas, failure.schemaListText(context))
        DeployFailure.Headline.SCHEMAS_PARTIAL ->
            context.getString(R.string.settings_misc_deploy_partial, failure.schemaListText(context))
        DeployFailure.Headline.ERROR ->
            context.getString(R.string.settings_misc_deploy_failed_reason, failure.detail.orEmpty())
        DeployFailure.Headline.DELETE_ARTIFACT_FAILED ->
            context.getString(R.string.settings_misc_deploy_failed_delete, failure.detail.orEmpty())
    })
    failure.advice?.let {
        add(context.getString(if (it == DeployFailure.Advice.REDEPLOY) R.string.settings_misc_deploy_advice_redeploy
            else R.string.settings_misc_deploy_advice_disable))
    }
    failure.freeMb?.let { add(context.getString(R.string.settings_misc_deploy_low_storage, it)) }
}.joinToString("\n")

/** 「万象（wanxiang，缺少 rime_ice.prism.bin）」这样逐条列，方案名和 id 是数据。 */
private fun DeployFailure.schemaListText(context: Context): String =
    schemas.joinToString(context.getString(R.string.settings_misc_deploy_schema_separator)) {
        context.getString(R.string.settings_misc_deploy_schema_entry, it.name, it.id,
            schemaProblemText(context, it.problem, it.id))
    }

/** 一个方案没生效的原因。[schemaId] 进第一句：这台设备上没有 xxx.schema.yaml / 没有编译出 xxx.schema.yaml。 */
internal fun schemaProblemText(context: Context, problem: SchemaDeployProblem, schemaId: String): String =
    when (problem) {
        SchemaDeployProblem.SchemaFileMissing ->
            context.getString(R.string.settings_language_schema_problem_no_file, "$schemaId.schema.yaml")
        SchemaDeployProblem.NotCompiled ->
            context.getString(R.string.settings_language_schema_problem_not_compiled, "$schemaId.schema.yaml")
        SchemaDeployProblem.NoTranslator -> context.getString(R.string.settings_language_schema_problem_no_translator)
        SchemaDeployProblem.NoDictionary -> context.getString(R.string.settings_language_schema_problem_no_dictionary)
        SchemaDeployProblem.NotInSchemaList -> context.getString(R.string.settings_language_schema_problem_not_in_list)
        is SchemaDeployProblem.MissingArtifact ->
            context.getString(R.string.settings_language_schema_problem_missing_artifact, problem.name)
    }
