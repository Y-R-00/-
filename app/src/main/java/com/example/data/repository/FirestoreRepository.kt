package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.AppConstants
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.BannerSeverity
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.CustomModelConfig
import com.example.data.model.EvaluationEntry
import com.example.data.model.KnowledgeBaseMeta
import com.example.data.model.LeaderboardStat
import com.example.data.model.PlatformSettings
import com.example.data.model.PromptTemplate
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.WorkGroup
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class FirestoreRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100).ifBlank { "id_${UUID.randomUUID().toString().take(8)}" }

    private fun <T> Flow<T>.guardFirestore(op: OperationType, path: String, uid: String): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val ex = firestoreError ?: (error as? Exception)
            if (ex != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(ex, op, path)
            }
            throw error
        }

    // --- User Profile & RBAC ---

    suspend fun ensureCurrentUserProfile(): Result<UserProfile> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "users/${user.uid}"
        return try {
            val docRef = db.collection("users").document(user.uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                val profile = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserProfile(userId = user.uid, email = user.email.orEmpty(), displayName = user.displayName ?: "User")
                Result.success(profile)
            } else {
                val settingsRole = try {
                    val sSnap = db.collection("settings").document("platform").get().await()
                    val roleStr = sSnap.getString("defaultUserRole")
                    if (roleStr == UserRole.PENDING.name) UserRole.PENDING.name else UserRole.USER.name
                } catch (_: Exception) {
                    UserRole.USER.name
                }
                val isBootstrap = user.email.equals(AppConstants.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
                val role = if (isBootstrap) UserRole.ADMIN.name else settingsRole
                val name = (user.displayName ?: user.email?.substringBefore("@") ?: "User").take(100)
                val payload = mapOf(
                    "userId" to user.uid,
                    "email" to (user.email ?: "").take(254),
                    "displayName" to name,
                    "photoUrl" to user.photoUrl?.toString()?.take(1000),
                    "role" to role,
                    "groupIds" to emptyList<String>(),
                    "chatCount" to 0L,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
                val created = docRef.get().await()
                    .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserProfile(id = user.uid, userId = user.uid, email = user.email.orEmpty(), displayName = name, role = role)
                Result.success(created)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeCurrentUserProfile(uid: String): Flow<UserProfile?> = flow {
        if (uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.GET, path, uid)
        )
    }

    fun observeAllUsers(adminUid: String): Flow<List<UserProfile>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { it.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, path, adminUid)
        )
    }

    suspend fun adminUpdateUser(targetUid: String, displayName: String, role: UserRole, groupIds: List<String>): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            db.collection("users").document(targetUid).update(
                mapOf(
                    "displayName" to displayName.trim().take(100).ifBlank { "User" },
                    "role" to role.name,
                    "groupIds" to groupIds.take(20),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteUser(targetUid: String): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            db.collection("users").document(targetUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUserApiKeyHash(hash: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "apiKeyHash" to hash.take(128),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Chats & Messages ---

    fun observeChats(uid: String): Flow<List<ChatSession>> = flow {
        val path = "users/$uid/chats"
        emitAll(
            db.collection("users").document(uid).collection("chats")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(ChatSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, path, uid)
        )
    }

    suspend fun createChat(title: String, modelId: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val chatId = "chat_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val path = "users/$uid/chats/$chatId"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().take(160).ifBlank { "New Chat" },
                "modelId" to modelId.take(160).ifBlank { AppConstants.GEMINI_PRIMARY_MODEL },
                "pinned" to false,
                "archived" to false,
                "messageCount" to 0L,
                "previewText" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("chats").document(chatId).set(payload).await()
            try {
                db.collection("users").document(uid).update(
                    mapOf("chatCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            } catch (_: Exception) {}
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatMeta(
        chatId: String,
        title: String? = null,
        pinned: Boolean? = null,
        archived: Boolean? = null,
        modelId: String? = null,
        previewText: String? = null,
        incrementMsgCount: Long = 0L
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid/chats/$chatId"
        return try {
            val map = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.let { map["title"] = it.trim().take(160).ifBlank { "Chat" } }
            pinned?.let { map["pinned"] = it }
            archived?.let { map["archived"] = it }
            modelId?.let { map["modelId"] = it.take(160) }
            previewText?.let { map["previewText"] = it.take(400) }
            if (incrementMsgCount > 0) map["messageCount"] = FieldValue.increment(incrementMsgCount)
            db.collection("users").document(uid).collection("chats").document(chatId).update(map).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChat(chatId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid/chats/$chatId"
        return try {
            db.collection("users").document(uid).collection("chats").document(chatId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeMessages(uid: String, chatId: String): Flow<List<ChatMessage>> = flow {
        val path = "users/$uid/chats/$chatId/messages"
        emitAll(
            db.collection("users").document(uid).collection("chats").document(chatId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { it.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, path, uid)
        )
    }

    suspend fun addMessage(
        chatId: String,
        role: String,
        content: String,
        modelId: String,
        hasImage: Boolean = false,
        citationsText: String? = null,
        latencyMs: Long = 0L
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val msgId = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val path = "users/$uid/chats/$chatId/messages/$msgId"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "role" to role,
                "content" to content.take(100000),
                "modelId" to modelId.take(160),
                "hasImage" to hasImage,
                "citationsText" to citationsText?.take(10000),
                "rating" to 0L,
                "latencyMs" to latencyMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages").document(msgId).set(payload).await()
            updateChatMeta(
                chatId = chatId,
                previewText = content.replace("\n", " ").take(120),
                incrementMsgCount = 1L
            )
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun rateMessage(chatId: String, messageId: String, rating: Long): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid/chats/$chatId/messages/$messageId"
        return try {
            db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update("rating", rating.coerceIn(-1L, 1L)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchAllMessagesForExport(chatId: String): List<ChatMessage> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        return try {
            db.collection("users").document(uid).collection("chats").document(chatId)
                .collection("messages").orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await()
                .toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users/$uid/chats/$chatId/messages")
            emptyList()
        }
    }

    // --- Prompts Library ---

    fun observePrompts(uid: String): Flow<List<PromptTemplate>> = flow {
        val path = "users/$uid/prompts"
        emitAll(
            db.collection("users").document(uid).collection("prompts")
                .snapshots()
                .map { it.toObjects(PromptTemplate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, path, uid)
        )
    }

    suspend fun savePrompt(title: String, shortcut: String, body: String, category: String, shared: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val pid = "prm_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val path = "users/$uid/prompts/$pid"
        return try {
            val cleanShortcut = shortcut.trim().let { if (it.startsWith("/")) it else "/$it" }.take(40)
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().take(120),
                "shortcut" to cleanShortcut,
                "body" to body.trim().take(10000),
                "category" to category.trim().take(60).ifBlank { "General" },
                "shared" to shared,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("prompts").document(pid).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePrompt(promptId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        return try {
            db.collection("users").document(uid).collection("prompts").document(promptId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/prompts/$promptId")
            Result.failure(e)
        }
    }

    // --- Knowledge Base Metadata ---

    fun observeKnowledgeBases(uid: String): Flow<List<KnowledgeBaseMeta>> = flow {
        val path = "users/$uid/knowledgeBases"
        emitAll(
            db.collection("users").document(uid).collection("knowledgeBases")
                .snapshots()
                .map { it.toObjects(KnowledgeBaseMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, path, uid)
        )
    }

    suspend fun createKnowledgeBase(
        name: String,
        description: String,
        embeddingEngine: String,
        chunkSize: Long,
        chunkOverlap: Long
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val kbId = "kb_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
        val path = "users/$uid/knowledgeBases/$kbId"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "name" to name.trim().take(120),
                "description" to description.trim().take(600),
                "docCount" to 0L,
                "chunkCount" to 0L,
                "embeddingEngine" to embeddingEngine.take(80),
                "chunkSize" to chunkSize.coerceIn(64L, 8192L),
                "chunkOverlap" to chunkOverlap.coerceIn(0L, 2048L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("knowledgeBases").document(kbId).set(payload).await()
            Result.success(kbId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateKnowledgeBaseCounts(kbId: String, docCount: Long, chunkCount: Long): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        return try {
            db.collection("users").document(uid).collection("knowledgeBases").document(kbId).update(
                mapOf(
                    "docCount" to docCount.coerceAtLeast(0L),
                    "chunkCount" to chunkCount.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/knowledgeBases/$kbId")
            Result.failure(e)
        }
    }

    suspend fun deleteKnowledgeBase(kbId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        return try {
            db.collection("users").document(uid).collection("knowledgeBases").document(kbId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/knowledgeBases/$kbId")
            Result.failure(e)
        }
    }

    // --- Work Groups ---

    fun observeGroups(uid: String): Flow<List<WorkGroup>> = flow {
        emitAll(
            db.collection("groups")
                .snapshots()
                .map { it.toObjects(WorkGroup::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, "groups", uid)
        )
    }

    suspend fun saveGroup(group: WorkGroup): Result<Unit> {
        val gid = group.id.takeIf { it.isNotBlank() }?.let(::sanitizeId)
            ?: "grp_${System.currentTimeMillis()}"
        val path = "groups/$gid"
        return try {
            requireUserId()
            val payload = mapOf(
                "name" to group.name.trim().take(80),
                "description" to group.description.trim().take(400),
                "allowedModels" to group.allowedModels.take(50),
                "canUseKnowledge" to group.canUseKnowledge,
                "canUseTools" to group.canUseTools,
                "canUseNotes" to group.canUseNotes,
                "canExport" to group.canExport,
                "canCreateModels" to group.canCreateModels,
                "createdAt" to (group.createdAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("groups").document(gid).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteGroup(groupId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("groups").document(groupId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "groups/$groupId")
            Result.failure(e)
        }
    }

    // --- Platform Settings ---

    fun observePlatformSettings(uid: String): Flow<PlatformSettings> = flow {
        emitAll(
            db.collection("settings").document("platform")
                .snapshots()
                .map {
                    it.toObject(PlatformSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: PlatformSettings()
                }
                .guardFirestore(OperationType.GET, "settings/platform", uid)
        )
    }

    suspend fun savePlatformSettings(settings: PlatformSettings): Result<Unit> {
        val path = "settings/platform"
        return try {
            requireUserId()
            val severity = BannerSeverity.safeParse(settings.bannerSeverity).name
            val defRole = if (settings.defaultUserRole == UserRole.PENDING.name) UserRole.PENDING.name else UserRole.USER.name
            val payload = mapOf(
                "enableSignUps" to settings.enableSignUps,
                "defaultUserRole" to defRole,
                "enableApiKeys" to settings.enableApiKeys,
                "communityIntegration" to settings.communityIntegration,
                "bannerEnabled" to settings.bannerEnabled,
                "bannerText" to settings.bannerText.take(500),
                "bannerSeverity" to severity,
                "webhookUrl" to settings.webhookUrl.take(500),
                "webhookEvents" to settings.webhookEvents.take(200),
                "ollamaUrls" to settings.ollamaUrls.take(20),
                "ollamaLoadBalance" to settings.ollamaLoadBalance,
                "hiddenModels" to settings.hiddenModels.take(100),
                "ragEmbeddingEngine" to settings.ragEmbeddingEngine.take(100),
                "ragExtractionEngine" to settings.ragExtractionEngine.take(100),
                "ragChunkSize" to settings.ragChunkSize.coerceIn(64L, 8192L),
                "ragChunkOverlap" to settings.ragChunkOverlap.coerceIn(0L, 2048L),
                "ragHybridSearch" to settings.ragHybridSearch,
                "ragTopK" to settings.ragTopK.coerceIn(1L, 30L),
                "ragMinConfidence" to settings.ragMinConfidence.coerceIn(0.0, 1.0),
                "ragRerankerEnabled" to settings.ragRerankerEnabled,
                "webSearchEnabled" to settings.webSearchEnabled,
                "webSearchEngine" to settings.webSearchEngine.take(80),
                "webSearchEndpoint" to settings.webSearchEndpoint.take(500),
                "webSearchResultCount" to settings.webSearchResultCount.coerceIn(1L, 20L),
                "webSearchFetchContent" to settings.webSearchFetchContent,
                "webSearchSkipSsl" to settings.webSearchSkipSsl,
                "imageGenEngine" to settings.imageGenEngine.take(80),
                "imageGenEndpoint" to settings.imageGenEndpoint.take(500),
                "imageGenResolution" to settings.imageGenResolution.take(40),
                "imageGenSteps" to settings.imageGenSteps.coerceIn(1L, 150L),
                "sttEngine" to settings.sttEngine.take(80),
                "sttEndpoint" to settings.sttEndpoint.take(500),
                "ttsEngine" to settings.ttsEngine.take(80),
                "ttsEndpoint" to settings.ttsEndpoint.take(500),
                "pipelinesUrl" to settings.pipelinesUrl.take(500),
                "pipesEnabled" to settings.pipesEnabled,
                "filtersEnabled" to settings.filtersEnabled,
                "actionsEnabled" to settings.actionsEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("settings").document("platform").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Custom Models Registry ---

    fun observeCustomModels(uid: String): Flow<List<CustomModelConfig>> = flow {
        emitAll(
            db.collection("customModels")
                .snapshots()
                .map { it.toObjects(CustomModelConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, "customModels", uid)
        )
    }

    suspend fun saveCustomModel(model: CustomModelConfig): Result<Unit> {
        val mid = model.id.takeIf { it.isNotBlank() }?.let(::sanitizeId)
            ?: "mdl_${System.currentTimeMillis()}"
        return try {
            requireUserId()
            val payload = mapOf(
                "displayName" to model.displayName.trim().take(100),
                "description" to model.description.trim().take(500),
                "providerType" to model.providerType.take(60),
                "baseModelId" to model.baseModelId.trim().take(160),
                "endpointUrl" to model.endpointUrl.trim().take(500),
                "systemPrompt" to model.systemPrompt.take(10000),
                "temperature" to model.temperature.coerceIn(0.0, 2.0),
                "maxTokens" to model.maxTokens.coerceIn(64L, 131072L),
                "visible" to model.visible,
                "createdAt" to (model.createdAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("customModels").document(mid).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "customModels/$mid")
            Result.failure(e)
        }
    }

    suspend fun deleteCustomModel(modelId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("customModels").document(modelId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "customModels/$modelId")
            Result.failure(e)
        }
    }

    // --- Evaluations & Leaderboard ---

    fun observeLeaderboard(uid: String): Flow<List<LeaderboardStat>> = flow {
        emitAll(
            db.collection("leaderboard")
                .snapshots()
                .map { it.toObjects(LeaderboardStat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, "leaderboard", uid)
        )
    }

    fun observeEvaluations(uid: String, isAdmin: Boolean): Flow<List<EvaluationEntry>> = flow {
        val query = if (isAdmin) {
            db.collection("evaluations")
        } else {
            db.collection("evaluations").whereEqualTo("userId", uid)
        }
        emitAll(
            query.snapshots()
                .map { it.toObjects(EvaluationEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .guardFirestore(OperationType.LIST, "evaluations", uid)
        )
    }

    suspend fun submitEvaluation(
        modelId: String,
        modelDisplayName: String,
        rating: Long,
        tags: List<String>,
        comment: String,
        opponentModelId: String? = null,
        arenaWinner: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val evalId = "ev_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
        return try {
            val evalPayload = mapOf(
                "userId" to uid,
                "modelId" to modelId.take(160),
                "opponentModelId" to opponentModelId?.take(160),
                "rating" to rating.coerceIn(-1L, 1L),
                "arenaWinner" to arenaWinner?.take(160),
                "tags" to tags.take(10),
                "comment" to comment.trim().take(1000),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("evaluations").document(evalId).set(evalPayload).await()

            // Update non-PII leaderboard aggregate safely
            val key = sanitizeId(modelId)
            val lbRef = db.collection("leaderboard").document(key)
            val snap = lbRef.get().await()
            val isWin = arenaWinner == modelId
            val isMatch = opponentModelId != null
            if (snap.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "modelName" to modelDisplayName.take(160),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (rating > 0) updates["upVotes"] = FieldValue.increment(1L)
                if (rating < 0) updates["downVotes"] = FieldValue.increment(1L)
                if (isWin) updates["arenaWins"] = FieldValue.increment(1L)
                if (isMatch) updates["arenaMatches"] = FieldValue.increment(1L)
                lbRef.update(updates).await()
            } else {
                lbRef.set(
                    mapOf(
                        "modelName" to modelDisplayName.take(160),
                        "upVotes" to if (rating > 0) 1L else 0L,
                        "downVotes" to if (rating < 0) 1L else 0L,
                        "arenaWins" to if (isWin) 1L else 0L,
                        "arenaMatches" to if (isMatch) 1L else 0L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "evaluations/$evalId")
            Result.failure(e)
        }
    }
}
