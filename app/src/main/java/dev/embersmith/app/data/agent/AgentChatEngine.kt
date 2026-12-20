package dev.embersmith.app.data.agent

import dev.embersmith.app.data.chat.ChatEngine
import dev.embersmith.app.data.model.EmbersmithPrompts
import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatImage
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
 * Adds a tool loop to any streaming provider. The wire format stays provider neutral: a
 * model writes `ember_tool` JSON fences, the workspace executes them in order, and the
 * results go back as one user turn. There is no step cap; a repeat guard stops a model that
 * keeps issuing the identical call. EmberAgents reuse the loop without nested delegation.
 */
class AgentChatEngine(
    private val delegate: ChatEngine,
    private val workspace: WorkspaceRepository,
    private val agents: () -> List<EmberAgent>,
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
        val repeats = mutableMapOf<String, Int>()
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
            val parsed = AgentToolParser.parseAll(full)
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

            val executor = WorkspaceToolExecutor(workspace, agents) { agent, mission ->
                runSubagent(agent, mission, depth)
            }
            val results = StringBuilder()
            val resultImages = mutableListOf<ChatImage>()
            var repeated: String? = null
            parsed.calls.forEach { call ->
                val signature = call.name + "\u0000" + call.args.toString()
                val seen = (repeats[signature] ?: 0) + 1
                repeats[signature] = seen
                if (seen > MAX_REPEATS) {
                    if (repeated == null) repeated = call.name
                    return@forEach
                }
                val runId = UUID.randomUUID().toString()
                val title = AgentToolParser.title(call)
                emit(
                    ChatEvent.Tool(
                        ToolRun(id = runId, name = call.name, title = title, state = ToolRunState.Running),
                    ),
                )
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
                resultImages.addAll(result.images)
                result.usage?.let { usage ->
                    sawUsage = true
                    totalInput += usage.input ?: 0
                    totalOutput += usage.output ?: 0
                    emit(ChatEvent.Usage(TokenUsage(totalInput, totalOutput)))
                }
                results.append("<tool_result name=\"").append(call.name)
                    .append("\" ok=\"").append(result.ok).append("\">\n")
                    .append(result.text)
                    .append("\n</tool_result>\n")
            }

            nextRequest = nextRequest.copy(
                messages = nextRequest.messages + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = Role.Assistant,
                    text = full,
                ) + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = Role.User,
                    text = results.toString().trimEnd(),
                ),
                // Keep earlier images available while tools are being used, and add read_image.
                images = (nextRequest.images + resultImages).distinctBy { it.path },
            )
            val stopped = repeated
            if (stopped != null) {
                emit(
                    ChatEvent.Delta(
                        "\n\nI stopped because $stopped was called with the same arguments " +
                            "$MAX_REPEATS times. Tell me what to do differently and I will continue.",
                    ),
                )
                emit(ChatEvent.Done)
                return@flow
            }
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

    private companion object {
        const val MAX_REPEATS = 3
    }

    private fun toolPrompt(
        workspace: WorkspaceRepository,
        agents: List<EmberAgent>,
        vision: Boolean,
    ): String = buildString {
        append("\n\n## Embersmith tools\n")
        append("You can act through tools. To call them, output fenced blocks in this shape:\n")
        append("```ember_tool\n{\"name\":\"list_files\",\"args\":{\"path\":\"\"}}\n```\n")
        append("You may call several tools in one reply (up to 4 is a good batch); Embersmith ")
        append("executes every block in order and sends the results in tool_result messages, then ")
        append("you continue. Never invent a tool result. Paths are relative to the current ")
        append("working directory and cannot contain '..'.\n")
        append("Tools: list_files(path optional, recursive optional) to browse; ")
        append("read_files(paths) to read up to 8 files in one step; ")
        append("search_files(query, path optional, include optional) to find text across files; ")
        append("read_file(path); write_file(path, content) for a complete new or rewritten file ")
        append("(any text type: .kt, .py, .html, .json, .md, .css, .sh and so on); ")
        append("create_file(path) for an empty file; append_file(path, content) to add to a file; ")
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
