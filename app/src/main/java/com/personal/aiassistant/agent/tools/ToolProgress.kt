package com.personal.aiassistant.agent.tools

import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Lets a running tool emit live progress lines to the chat UI without changing [AgentTool]'s
 * signature. Tools read it through [reportToolProgress]; outside the chat loop (e.g. background
 * watch runs) there is no element and reporting is a no-op.
 */
class ToolProgressElement(
    private val reporter: suspend (stage: String, detail: String) -> Unit
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<ToolProgressElement>

    suspend fun report(stage: String, detail: String) {
        reporter(stage, detail)
    }
}

suspend fun reportToolProgress(stage: String, detail: String) {
    currentCoroutineContext()[ToolProgressElement]?.report(stage, detail)
}
