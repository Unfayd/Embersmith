package dev.embersmith.app

import android.app.Application
import android.content.Context
import dev.embersmith.app.data.agent.AgentChatEngine
import dev.embersmith.app.data.agent.AgentStore
import dev.embersmith.app.data.agent.FileAgentStore
import dev.embersmith.app.data.chat.ChatEngine
import dev.embersmith.app.data.chat.FileSessionStore
import dev.embersmith.app.data.chat.RemoteChatEngine
import dev.embersmith.app.data.chat.SessionStore
import dev.embersmith.app.data.keys.KeyVault
import dev.embersmith.app.data.keys.KeystoreKeyVault
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.net.ProviderHttp
import dev.embersmith.app.data.provider.GeminiClient
import dev.embersmith.app.data.provider.GroqClient
import dev.embersmith.app.data.provider.LlmClient
import dev.embersmith.app.data.provider.NimClient
import dev.embersmith.app.data.provider.OpenRouterClient
import dev.embersmith.app.data.provider.RemoteKeyValidator
import dev.embersmith.app.data.provider.WorkersAiClient
import dev.embersmith.app.data.settings.DataStoreSettingsRepository
import dev.embersmith.app.data.settings.SettingsRepository
import dev.embersmith.app.data.skills.SkillStore
import dev.embersmith.app.data.workspace.SafWorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceRepository

class EmbersmithApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual service locator. One graph, built once, shared by every ViewModel. */
class AppContainer(context: Context) {
    private val http = ProviderHttp()

    private val clients: Map<ProviderId, LlmClient> = mapOf(
        ProviderId.Gemini to GeminiClient(http),
        ProviderId.Cloudflare to WorkersAiClient(http),
        ProviderId.Nvidia to NimClient(http),
        ProviderId.OpenRouter to OpenRouterClient(http),
        ProviderId.Groq to GroqClient(http),
    )

    val keyVault: KeyVault = KeystoreKeyVault(context)
    val settings: SettingsRepository = DataStoreSettingsRepository(
        context = context,
        vault = keyVault,
        validator = RemoteKeyValidator(clients),
        clients = clients,
    )
    val sessionStore: SessionStore = FileSessionStore(context)
    val workspace: WorkspaceRepository = SafWorkspaceRepository(context)
    val agents: AgentStore = FileAgentStore(context)
    val skills: SkillStore = SkillStore(context)
    val chatEngine: ChatEngine = AgentChatEngine(
        delegate = RemoteChatEngine(clients, keyVault),
        workspace = workspace,
        agents = { agents.state.value },
    )
}
