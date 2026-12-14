package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.rime.SchemaDeployProblem

/**
 * 「已安装的方案」里每个开着的方案那一行的应用结果（11-15 用户：部署完不知道生效没有，失败也只弹一个含糊的框）。
 * [deployed] 是编译出的方案列表（build/default.yaml），[problems] 是上次部署没生效的方案和原因；
 * 文字在 [localizedText] 里按资源说。
 */
internal sealed class SchemaApplyStatus(val isError: Boolean = false) {
    object Applying : SchemaApplyStatus()
    object Applied : SchemaApplyStatus()
    object Pending : SchemaApplyStatus()
    class Failed(val problem: SchemaDeployProblem) : SchemaApplyStatus(isError = true)

    companion object {
        /** 关着的方案、内置英文不显示。正在应用时，还没进列表的方案显示「正在应用」，已生效的保持「已生效」。 */
        fun of(id: String, enabled: Boolean, applying: Boolean, deployed: Set<String>?,
               problems: Map<String, SchemaDeployProblem>): SchemaApplyStatus? {
            if (!enabled) return null
            val inList = deployed?.contains(id) == true
            return when {
                applying && !inList -> Applying
                !applying && problems[id] != null -> Failed(problems.getValue(id))
                inList -> Applied
                applying -> Applying
                else -> Pending
            }
        }
    }
}
