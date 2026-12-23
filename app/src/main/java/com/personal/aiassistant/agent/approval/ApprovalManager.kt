package com.personal.aiassistant.agent.approval

import com.personal.aiassistant.agent.tools.AgentTool
import com.personal.aiassistant.agent.tools.ToolContext
import com.personal.aiassistant.agent.tools.parseArguments
import com.personal.aiassistant.core.database.PendingActionDao
import com.personal.aiassistant.core.database.PendingActionEntity
import com.personal.aiassistant.core.network.ToolCall
import com.personal.aiassistant.domain.PendingStatus
import com.personal.aiassistant.domain.ToolResult

/**
 * Owns the human-in-the-loop gate for write tools. The agent loop can only *create* a pending
 * action; execution happens exclusively through [executeApproved], which is called after the
 * user taps Confirm in the UI. The model cannot bypass this path.
 */
class ApprovalManager(private val pendingActionDao: PendingActionDao) {

    suspend fun createPendingAction(
        conversationId: Long,
        call: ToolCall,
        tool: AgentTool,
        preview: String
    ): PendingActionEntity {
        check(tool.requiresConfirmation) { "Tool ${tool.name} does not require confirmation." }
        val entity = PendingActionEntity(
            conversationId = conversationId,
            toolCallId = call.id,
            toolName = call.name,
            argumentsJson = call.arguments,
            preview = preview,
            status = PendingStatus.PENDING
        )
        val id = pendingActionDao.insert(entity)
        return entity.copy(id = id)
    }

    suspend fun executeApproved(
        actionId: Long,
        ctx: ToolContext,
        registry: com.personal.aiassistant.agent.tools.ToolRegistry
    ): PendingActionEntity? {
        val action = pendingActionDao.getById(actionId) ?: return null
        if (action.status != PendingStatus.PENDING) return action
        val tool = registry.get(action.toolName)
        if (tool == null) {
            val failed = action.copy(
                status = PendingStatus.FAILED,
                resultJson = "Unknown tool: ${action.toolName}",
                resultSuccess = false,
                resolvedAt = System.currentTimeMillis()
            )
            pendingActionDao.update(failed)
            return failed
        }
        val approved = action.copy(status = PendingStatus.APPROVED)
        pendingActionDao.update(approved)
        val args = parseArguments(action.argumentsJson)
        val result = try {
            tool.execute(args, ctx, action.conversationId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult.error(e.message ?: "Tool execution failed.")
        }
        val resolved = approved.copy(
            status = if (result.success) PendingStatus.EXECUTED else PendingStatus.FAILED,
            resultJson = result.content,
            resultSuccess = result.success,
            resolvedAt = System.currentTimeMillis()
        )
        pendingActionDao.update(resolved)
        return resolved
    }

    suspend fun reject(actionId: Long): PendingActionEntity? {
        val action = pendingActionDao.getById(actionId) ?: return null
        if (action.status != PendingStatus.PENDING) return action
        val rejected = action.copy(
            status = PendingStatus.REJECTED,
            resultJson = "The user declined this action. It was NOT executed.",
            resultSuccess = false,
            resolvedAt = System.currentTimeMillis()
        )
        pendingActionDao.update(rejected)
        return rejected
    }

    suspend fun hasPending(conversationId: Long): Boolean =
        pendingActionDao.countPending(conversationId) > 0
}
