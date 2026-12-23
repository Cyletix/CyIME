package com.kingzcheung.xime.plugin.core.lua

/**
 * 异步候选提供者（manifest capabilities.candidate_provider）的请求/响应模型。
 *
 * 交互语义：宿主在打字停顿后异步调用插件 `provideCandidates(request)`，插件可在自己的执行线程上
 * 做网络等耗时操作，返回候选列表；宿主统一负责加载占位、超时、取消、版本校验、候选栏插入和可选的选词学习。
 * 宿主不会把密码框、无痕、终端、内部输入框或工具面板输入交给插件。
 */

/** 一次异步候选请求：只带当前编码与输入形态，不带剪贴板、历史上屏或本地候选列表。 */
data class CandidateProviderRequest(
    /** 引擎原始输入串（26 键字母、14 键合并键字母或九键数字）。 */
    val inputText: String,
    /** 候选栏显示的上屏前编码（带音节分隔符等）。 */
    val preedit: String,
    /** 宿主可还原出的读音提示（拼音引擎为规范化全拼，小写 a-z、无分隔；其他方案可能为空）。 */
    val reading: String,
    val schemaId: String,
    val language: String,
    val scheme: String,
    val layout: String,
    val layoutKind: String,
    val mode: String,
)

/** 插件返回的一个候选；text 上屏，comment 只用于候选栏注释（可空）。 */
data class CandidateProviderCandidate(
    val text: String,
    val comment: String = "",
)

sealed interface CandidateProviderOutcome {
    /** 插件未导出函数、返回 nil 或空列表：正常无结果。 */
    data object NoResponse : CandidateProviderOutcome

    /** 超时、Lua 报错或响应结构非法：宿主丢弃结果并移除加载占位。 */
    data object Failed : CandidateProviderOutcome

    data class Success(val candidates: List<CandidateProviderCandidate>) : CandidateProviderOutcome
}
