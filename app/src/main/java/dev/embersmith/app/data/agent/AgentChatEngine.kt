package dev.embersmith.app.data.agent

import dev.embersmith.app.data.chat.ChatEngine
import dev.embersmith.app.data.model.EmbersmithPrompts
import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.model.ToolRun
import dev.embersmith.app.data.model.ToolRunState
import dev.embersmith.app.data.workspace.WorkspaceRepository
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Adds a bounded tool loop to any streaming provider. The wire format stays provider
 * neutral: a model writes one `ember_tool` JSON fence, the workspace executes it, and the
 * result goes back as a user turn. EmberAgents use the same loop without nested delegation.
 */
class AgentChatEngine(
    private val delegate: ChatEngine,
    private val workspace: WorkspaceRepository,
    private val agents: () -> List<EmberAgent>,
    private val maxToolSteps: Int = 10,
) : ChatEngine {

    override fun stream(request: ChatRequest): Flow<ChatEvent> = streamInternal(request, depth = 0)

    private fun streamInternal(request: ChatRequest, depth: Int): Flow<ChatEvent> = flow {
        val configuredAgents = agents()
        val toolsEnabled = workspace.state.value.open || configuredAgents.isNotEmpty()
        val baseRequest = if (toolsEnabled) {
            request.copy(
                systemPrompt = request.systemPrompt + toolPrompt(
                    workspace = workspace,
                    agents = if (depth == 0) configuredAgents else emptyList(),
                    vision = request.model.vision,
                ),
            )
        } else {
            request
        }

        var nextRequest = baseRequest
        var steps = 0
        var totalInput = 0
        var totalOutput = 0
        var sawUsage = false

        while (true) {
            val turn = StringBuilder()
            var emitted = 0
            var failed = false
            var latestUsage: TokenUsage? = null

            delegate.stream(nextRequest).collect { event ->
                when (event) {
                    is ChatEvent.Delta -> {
                        turn.append(event.text)
                        val safe = AgentToolParser.streamSafePrefix(turn.toString())
                        if (safe.length > emitted) {
                            emit(ChatEvent.Delta(safe.substring(emitted)))
                            emitted = safe.length
                        }
                    }

                    is ChatEvent.Usage -> latestUsage = event.usage
                    is ChatEvent.Tool -> Unit // The delegate is a plain remote engine.
                    ChatEvent.Done -> Unit
                    is ChatEvent.Failed -> {
                        emit(event)
                        failed = true
                    }
                }
            }
            if (failed) return@flow

            latestUsage?.let { usage ->
                sawUsage = true
                totalInput += usage.input ?: 0
                totalOutput += usage.output ?: 0
                emit(
                    ChatEvent.Usage(
                        TokenUsage(
                            input = totalInput.takeIf { sawUsage },
                            output = totalOutput.takeIf { sawUsage },
                        ),
                    ),
                )
            }

            val full = turn.toString()
            val parsed = AgentToolParser.parse(full)
            if (parsed == null) {
                if (full.length > emitted) emit(ChatEvent.Delta(full.substring(emitted)))
                emit(ChatEvent.Done)
                return@flow
            }

            val visible = parsed.visibleText
            if (visible.length > emitted) {
                emit(ChatEvent.Delta(visible.substring(emitted)))
                emitted = visible.length
            }

            val call = parsed.call
            if (steps >= maxToolSteps) {
                emit(ChatEvent.Delta("\n\nI reached the tool step limit. Ask me to continue."))
                emit(ChatEvent.Done)
                return@flow
            }
            val runId = UUID.randomUUID().toString()
            val title = AgentToolParser.title(call)
            emit(
                ChatEvent.Tool(
                    ToolRun(id = runId, name = call.name, title = title, state = ToolRunState.Running),
                ),
            )

            val executor = WorkspaceToolExecutor(workspace, agents) { agent, mission ->
                runSubagent(agent, mission, depth)
            }
            val result = if (depth > 0 && call.name == "ember_agent") {
                AgentToolResult("Nested EmberAgent delegation is disabled", ok = false)
            } else {
                executor.execute(call, nextRequest.model.vision)
            }
            emit(
                ChatEvent.Tool(
                    ToolRun(
                        id = runId,
                        name = call.name,
                        title = title,
                        detail = result.text.replace(Regex("\\s+"), " ").take(180),
                        state = if (result.ok) ToolRunState.Complete else ToolRunState.Failed,
                    ),
                ),
            )

            result.usage?.let { usage ->
                sawUsage = true
                totalInput += usage.input ?: 0
                totalOutput += usage.output ?: 0
                emit(ChatEvent.Usage(TokenUsage(totalInput, totalOutput)))
            }

            nextRequest = nextRequest.copy(
                messages = nextRequest.messages + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = Role.Assistant,
                    text = full,
                ) + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = Role.User,
                    text = buildString {
                        append("<tool_result name=\"")
                        append(call.name)
                        append("\" ok=\"")
                        append(result.ok)
                        append("\">\n")
                        append(result.text)
                        append("\n</tool_result>")
                    },
                ),
                // Keep earlier images available while tools are being used, and add read_image.
                images = (nextRequest.images + result.images).distinctBy { it.path },
                systemPrompt = if (steps + 1 >= maxToolSteps) {
                    nextRequest.systemPrompt + "\nThe tool step limit is reached. Give your final answer without more tools."
                } else {
                    nextRequest.systemPrompt
                },
            )
            steps += 1
        }
    }

    private suspend fun runSubagent(agent: EmberAgent, mission: String, depth: Int): AgentToolResult {
        val request = ChatRequest(
            model = agent.model,
            messages = listOf(
                ChatMessage(id = UUID.randomUUID().toString(), role = Role.User, text = mission),
            ),
            systemPrompt = EmbersmithPrompts.system + "\n\nYou are the EmberAgent named ${agent.name}. " +
                "Your mission and working style:\n${agent.mission}\n" +
                "Complete the delegated task only. Return concrete findings or changes, not a plan " +
                "for the parent agent. Do not delegate to another agent.",
        )
        val answer = StringBuilder()
        var failure: String? = null
        var usage: TokenUsage? = null
        streamInternal(request, depth + 1).collect { event ->
            when (event) {
                is ChatEvent.Delta -> answer.append(event.text)
                is ChatEvent.Failed -> failure = event.message
                is ChatEvent.Usage -> usage = event.usage
                else -> Unit
            }
        }
        val failed = failure
        return if (failed != null) {
            AgentToolResult("EmberAgent ${agent.name} failed: $failed", ok = false, usage = usage)
        } else {
            AgentToolResult(
                text = answer.toString().trim().ifBlank { "EmberAgent ${agent.name} returned no findings" },
                usage = usage,
            )
        }
    }

    private fun toolPrompt(
        workspace: WorkspaceRepository,
        agents: List<EmberAgent>,
        vision: Boolean,
    ): String = buildString {
        append("\n\n## Embersmith tools\n")
        append("You can act through tools. To call one, output exactly one fenced block in this shape:\n")
        append("```ember_tool\n{\"name\":\"list_files\",\"args\":{\"path\":\"\"}}\n```\n")
        append("Use one tool per reply. Never invent a tool result; Embersmith executes it and sends ")
        append("the result in a tool_result message, then you continue. Paths are relative to the ")
        append("current working directory and cannot contain '..'.\n")
        append("Tools: list_files(path optional, recursive optional) to browse; ")
        append("read_files(paths) to read up to 8 files in one step; ")
        append("search_files(query, path optional, include optional) to find text across files; ")
        append("read_file(path); write_file(path, content) for a complete new or rewritten file; ")
        append("create_folder(path). ")
        append("To scan a project, call list_files with recursive=true, then read_files on the ")
        append("relevant paths, or search_files when you know a symbol or phrase. ")
        if (vision) {
            append("read_image(path) attaches a PNG/JPEG/WebP for you to inspect. ")
        } else {
            append("This model cannot see images, so do not call read_image. ")
        }
        if (agents.isNotEmpty()) {
            append("ember_agent(name, mission) delegates one bounded task to a configured specialist:\n")
            agents.forEach { agent ->
                append("- ${agent.name} (${agent.model.label}): ")
                append(agent.mission.replace('\n', ' ').take(220))
                append('\n')
            }
            append("Delegate only when a specialist helps; do not delegate the same task repeatedly.")
        }
        val state = workspace.state.value
        if (state.open) {
            append("\nCurrent working directory: ${state.name ?: "workspace"}")
            if (state.directory.isNotBlank()) append(" / ${state.directory}")
            append(". Inspect files before changing them.")
        } else {
            append("\nNo workspace folder is open; file tools will explain that until the user picks one.")
        }
    }
}
