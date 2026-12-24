package com.localmind.departmentai.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.localmind.departmentai.LocalMindApp
import com.localmind.departmentai.domain.admin.AdminNotice
import com.localmind.departmentai.domain.inference.LlamaNativeBridge
import com.localmind.departmentai.domain.model.ChatMessage
import com.localmind.departmentai.domain.model.Citation
import com.localmind.departmentai.domain.model.Conversation
import com.localmind.departmentai.domain.model.MessageRole
import com.localmind.departmentai.domain.model.ModelConnectionStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiState(
    val conversations: List<Conversation> = emptyList(),
    val activeConversationId: Long? = null,
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val isGenerating: Boolean = false,
    val modelStatus: ModelConnectionStatus = ModelConnectionStatus.None,
    val departmentName: String = "Department Knowledge Base",
    val documentCount: Int = 0,
    val selectedCitation: Citation? = null,
    val showHistorySheet: Boolean = false,
    val pinnedNotice: AdminNotice? = null
)

class ChatViewModel(private val app: LocalMindApp) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState(modelStatus = app.modelStatus.value))
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            app.documentRepository.documents.collect { docs ->
                _uiState.update { it.copy(documentCount = docs.size) }
            }
        }
        viewModelScope.launch {
            app.modelStatus.collect { status ->
                _uiState.update { it.copy(modelStatus = status) }
            }
        }
        viewModelScope.launch {
            app.adminRepository.notices.collect { notices ->
                _uiState.update { it.copy(pinnedNotice = notices.firstOrNull { n -> n.isPinned }) }
            }
        }
        refreshState()
    }

    fun refreshState() {
        viewModelScope.launch {
            val settings = app.preferencesStore.loadSettings()
            val conversations = app.chatRepository.listConversations()
            val activeId = _uiState.value.activeConversationId ?: conversations.firstOrNull()?.id
            val messages = if (activeId != null) app.chatRepository.getMessages(activeId) else emptyList()

            _uiState.update {
                it.copy(
                    conversations = conversations,
                    activeConversationId = activeId,
                    messages = messages,
                    modelStatus = app.modelStatus.value,
                    departmentName = settings.departmentName
                )
            }
        }
    }

    fun reconnectModel() {
        viewModelScope.launch {
            app.ensureModelLoaded()
        }
    }

    fun onInputChanged(value: String) {
        _uiState.update { it.copy(inputText = value) }
    }

    fun sendMessage() {
        val question = _uiState.value.inputText.trim()
        if (question.isEmpty() || _uiState.value.isGenerating) return

        generationJob = viewModelScope.launch {
            // Auto-reconnect model seamlessly if OS reclaimed memory while idle/backgrounded
            if (!LlamaNativeBridge.isModelLoaded()) {
                app.ensureModelLoaded()
            }

            val settings = app.preferencesStore.loadSettings()
            var convId = _uiState.value.activeConversationId
            if (convId == null) {
                val created = app.chatRepository.createConversation(question.take(48))
                convId = created.id
            }

            val userMsg = ChatMessage(
                conversationId = convId,
                role = MessageRole.USER,
                content = question
            )
            val savedUserId = app.chatRepository.saveMessage(userMsg)
            val persistedUser = userMsg.copy(id = savedUserId)

            val streamingPlaceholder = ChatMessage(
                id = -System.currentTimeMillis(),
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                content = "",
                isStreaming = true
            )

            _uiState.update { state ->
                state.copy(
                    activeConversationId = convId,
                    inputText = "",
                    isGenerating = true,
                    messages = state.messages + persistedUser + streamingPlaceholder
                )
            }

            val recentHistory = _uiState.value.messages
                .filter { it.id > 0L && it.id != persistedUser.id }
                .takeLast(6)

            val result = try {
                app.ragPipeline.answer(
                    question = question,
                    settings = settings,
                    history = recentHistory,
                    adminRepository = app.adminRepository,
                    allowGeneralAiFallback = app.adminAuthManager.allowGeneralAiFallback.value &&
                        (app.userAuthManager.currentUser.value?.allowGeneralAi ?: true),
                    onPartialToken = { partial ->
                        _uiState.update { state ->
                            val updated = state.messages.map { msg ->
                                if (msg.id == streamingPlaceholder.id) msg.copy(content = partial) else msg
                            }
                            state.copy(messages = updated)
                        }
                    }
                )
            } catch (e: Exception) {
                com.localmind.departmentai.domain.rag.RagAnswerResult(
                    text = "An error occurred while answering: ${e.message ?: "unknown error"}",
                    citations = emptyList(),
                    hasConflict = false,
                    isUnsupported = false
                )
            }

            val finalAssistantMsg = ChatMessage(
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                content = result.text,
                citations = result.citations,
                hasConflict = result.hasConflict,
                isUnsupported = result.isUnsupported,
                isGeneralLocalAnswer = result.isGeneralLocalAnswer,
                isAdminVerified = result.isAdminVerified,
                isStreaming = false
            )
            val savedAssistantId = app.chatRepository.saveMessage(finalAssistantMsg)
            val conversations = app.chatRepository.listConversations()

            _uiState.update { state ->
                val updated = state.messages.map { msg ->
                    if (msg.id == streamingPlaceholder.id) finalAssistantMsg.copy(id = savedAssistantId) else msg
                }
                state.copy(
                    conversations = conversations,
                    messages = updated,
                    isGenerating = false
                )
            }
        }
    }

    fun regenerateQuestion(question: String) {
        val clean = question.trim()
        if (clean.isEmpty() || _uiState.value.isGenerating) return
        _uiState.update { it.copy(inputText = clean) }
        sendMessage()
    }

    fun resolveDocumentPath(documentName: String): String? {
        return app.documentRepository.documents.value
            .firstOrNull { it.name.equals(documentName, ignoreCase = true) }
            ?.storedPath
    }

    fun stopGeneration() {
        LlamaNativeBridge.stopGeneration()
        generationJob?.cancel()
        _uiState.update { state ->
            state.copy(
                isGenerating = false,
                messages = state.messages.map { if (it.isStreaming) it.copy(isStreaming = false) else it }
            )
        }
    }

    fun startNewChat() {
        if (_uiState.value.isGenerating) stopGeneration()
        _uiState.update {
            it.copy(
                activeConversationId = null,
                messages = emptyList(),
                showHistorySheet = false
            )
        }
    }

    fun selectConversation(conversationId: Long) {
        if (_uiState.value.isGenerating) stopGeneration()
        viewModelScope.launch {
            val messages = app.chatRepository.getMessages(conversationId)
            _uiState.update {
                it.copy(
                    activeConversationId = conversationId,
                    messages = messages,
                    showHistorySheet = false
                )
            }
        }
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            app.chatRepository.deleteConversation(conversationId)
            val remaining = app.chatRepository.listConversations()
            val newActiveId = if (_uiState.value.activeConversationId == conversationId) {
                remaining.firstOrNull()?.id
            } else {
                _uiState.value.activeConversationId
            }
            val messages = if (newActiveId != null) app.chatRepository.getMessages(newActiveId) else emptyList()
            _uiState.update {
                it.copy(
                    conversations = remaining,
                    activeConversationId = newActiveId,
                    messages = messages
                )
            }
        }
    }

    fun setShowHistorySheet(show: Boolean) {
        _uiState.update { it.copy(showHistorySheet = show) }
    }

    fun selectCitation(citation: Citation?) {
        _uiState.update { it.copy(selectedCitation = citation) }
    }
}
