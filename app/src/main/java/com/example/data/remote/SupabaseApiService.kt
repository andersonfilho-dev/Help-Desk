package com.example.data.remote

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface SupabaseApiService {

    // --- SUPABASE AUTH (/auth/v1) ---
    @POST("auth/v1/token?grant_type=password")
    suspend fun signIn(@Body body: SignInRequest): Response<AuthResponseDto>

    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refreshToken(@Body body: RefreshTokenRequest): Response<AuthResponseDto>

    @POST("auth/v1/signup")
    suspend fun signUp(@Body body: SignUpRequest): Response<AuthResponseDto>

    @POST("auth/v1/recover")
    suspend fun recoverPassword(@Body body: RecoverPasswordRequest): Response<ResponseBody>

    @PUT("auth/v1/user")
    suspend fun updateUserPassword(
        @Header("Authorization") bearer: String,
        @Body body: UpdatePasswordRequest
    ): Response<ResponseBody>

    @POST("auth/v1/logout")
    suspend fun signOut(@Header("Authorization") bearer: String): Response<ResponseBody>

    // --- PROFILES ---
    @Headers("Cache-Control: no-cache")
    @GET("rest/v1/profiles")
    suspend fun getProfiles(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("id") idFilter: String? = null,
        @Query("order") order: String? = null
    ): Response<List<ProfileDto>>

    @Headers("Prefer: resolution=ignore-duplicates,return=representation")
    @POST("rest/v1/profiles")
    suspend fun createOwnPendingProfile(
        @Header("Authorization") bearer: String,
        @Body body: CreateProfileFallbackDto
    ): Response<List<ProfileDto>>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/profiles")
    suspend fun patchOwnProfile(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any>
    ): Response<List<ProfileDto>>

    // --- USER DEVICES ---
    @GET("rest/v1/user_devices")
    suspend fun getDevices(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("user_id") userIdFilter: String? = null,
        @Query("order") order: String = "last_seen_at.desc"
    ): Response<List<UserDeviceDto>>

    @Headers("Prefer: resolution=merge-duplicates,return=representation")
    @POST("rest/v1/user_devices")
    suspend fun upsertDevice(
        @Header("Authorization") bearer: String,
        @Query("on_conflict") onConflict: String = "user_id,installation_uuid",
        @Body body: UserDeviceUpsertDto
    ): Response<List<UserDeviceDto>>

    @PATCH("rest/v1/user_devices")
    suspend fun patchDevice(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ResponseBody>

    @PATCH("rest/v1/user_devices")
    suspend fun patchDeviceByInstallation(
        @Header("Authorization") bearer: String,
        @Query("user_id") userIdFilter: String,
        @Query("installation_uuid") installationUuidFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ResponseBody>

    // --- FCM DEVICE TOKENS ---
    @Headers("Prefer: resolution=merge-duplicates,return=representation")
    @POST("rest/v1/device_tokens")
    suspend fun upsertDeviceToken(
        @Header("Authorization") bearer: String,
        @Query("on_conflict") onConflict: String = "user_id,installation_id",
        @Body body: DeviceTokenUpsertDto
    ): Response<List<DeviceTokenDto>>

    @PATCH("rest/v1/device_tokens")
    suspend fun deactivateDeviceToken(
        @Header("Authorization") bearer: String,
        @Query("user_id") userIdFilter: String,
        @Query("installation_id") installationIdFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any>
    ): Response<ResponseBody>

    // --- TICKETS ---
    @GET("rest/v1/tickets")
    suspend fun getTickets(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "opened_at.desc",
        @Query("limit") limit: Int = 100
    ): Response<List<TicketDto>>

    @GET("rest/v1/tickets")
    suspend fun getTicketById(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("id") idFilter: String,
        @Query("limit") limit: Int = 1
    ): Response<List<TicketDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/tickets")
    suspend fun createTicket(
        @Header("Authorization") bearer: String,
        @Body body: CreateTicketDto
    ): Response<List<TicketDto>>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/tickets")
    suspend fun updateTicket(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any?>
    ): Response<List<TicketDto>>

    @DELETE("rest/v1/tickets")
    suspend fun deleteTicket(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String
    ): Response<ResponseBody>

    // --- TICKET COMMENTS ---
    @GET("rest/v1/ticket_comments")
    suspend fun getTicketComments(
        @Header("Authorization") bearer: String,
        @Query("ticket_id") ticketIdFilter: String,
        @Query("order") order: String = "created_at.asc"
    ): Response<List<TicketCommentDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/ticket_comments")
    suspend fun addTicketComment(
        @Header("Authorization") bearer: String,
        @Body body: CreateTicketCommentDto
    ): Response<List<TicketCommentDto>>

    // --- TICKET HISTORY ---
    @GET("rest/v1/ticket_history")
    suspend fun getTicketHistory(
        @Header("Authorization") bearer: String,
        @Query("ticket_id") ticketIdFilter: String,
        @Query("order") order: String = "created_at.desc"
    ): Response<List<TicketHistoryDto>>

    @POST("rest/v1/ticket_history")
    suspend fun addTicketHistory(
        @Header("Authorization") bearer: String,
        @Body body: CreateTicketHistoryDto
    ): Response<ResponseBody>

    // --- TICKET ATTACHMENTS & STORAGE ---
    @GET("rest/v1/ticket_attachments")
    suspend fun getTicketAttachments(
        @Header("Authorization") bearer: String,
        @Query("ticket_id") ticketIdFilter: String,
        @Query("order") order: String = "created_at.desc"
    ): Response<List<TicketAttachmentDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/ticket_attachments")
    suspend fun registerTicketAttachment(
        @Header("Authorization") bearer: String,
        @Body body: CreateTicketAttachmentDto
    ): Response<List<TicketAttachmentDto>>

    @POST("storage/v1/object/ticket-attachments/{objectPath}")
    suspend fun uploadAttachmentBinary(
        @Header("Authorization") bearer: String,
        @Header("x-upsert") upsert: String = "false",
        @Path(value = "objectPath", encoded = true) objectPath: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @POST("storage/v1/object/app-releases/{objectPath}")
    suspend fun uploadAppReleaseBinary(
        @Header("Authorization") bearer: String,
        @Header("x-upsert") upsert: String = "true",
        @Path(value = "objectPath", encoded = true) objectPath: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    // --- ASSETS (INVENTÁRIO PATRIMONIAL) ---
    @GET("rest/v1/assets")
    suspend fun getAssets(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "patrimony_code.asc"
    ): Response<List<AssetDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/assets")
    suspend fun createAsset(
        @Header("Authorization") bearer: String,
        @Body body: CreateAssetDto
    ): Response<List<AssetDto>>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/assets")
    suspend fun updateAsset(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any?>
    ): Response<List<AssetDto>>

    // --- MAINTENANCE ---
    @GET("rest/v1/maintenance_records")
    suspend fun getMaintenanceRecords(
        @Header("Authorization") bearer: String,
        @Query("asset_id") assetIdFilter: String? = null,
        @Query("order") order: String = "performed_at.desc"
    ): Response<List<MaintenanceRecordDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/maintenance_records")
    suspend fun createMaintenanceRecord(
        @Header("Authorization") bearer: String,
        @Body body: CreateMaintenanceDto
    ): Response<List<MaintenanceRecordDto>>

    // --- NOTIFICATIONS ---
    @GET("rest/v1/notifications")
    suspend fun getNotifications(
        @Header("Authorization") bearer: String,
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 50
    ): Response<List<NotificationDto>>

    @PATCH("rest/v1/notifications")
    suspend fun markNotificationRead(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any> = mapOf("is_read" to true)
    ): Response<ResponseBody>

    @PATCH("rest/v1/notifications")
    suspend fun markAllNotificationsRead(
        @Header("Authorization") bearer: String,
        @Query("user_id") userIdFilter: String,
        @Query("is_read") unreadFilter: String = "eq.false",
        @Body patch: Map<String, @JvmSuppressWildcards Any> = mapOf("is_read" to true)
    ): Response<ResponseBody>

    @DELETE("rest/v1/notifications")
    suspend fun deleteReadNotifications(
        @Header("Authorization") bearer: String,
        @Query("user_id") userIdFilter: String,
        @Query("is_read") readFilter: String = "eq.true"
    ): Response<ResponseBody>

    // --- AUDIT LOGS ---
    @GET("rest/v1/audit_logs")
    suspend fun getAuditLogs(
        @Header("Authorization") bearer: String,
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 100
    ): Response<List<AuditLogDto>>

    // --- PUBLIC CATALOGS (SETORES E PATENTES) ---
    @GET("rest/v1/sectors")
    suspend fun getSectors(
        @Query("select") select: String = "*",
        @Query("order") order: String = "name.asc"
    ): Response<List<SectorDto>>

    @GET("rest/v1/military_ranks")
    suspend fun getMilitaryRanks(
        @Query("select") select: String = "*",
        @Query("order") order: String = "sort_order.asc,rank_level.desc"
    ): Response<List<MilitaryRankCatalogDto>>

    @Headers("Cache-Control: no-cache")
    @GET("rest/v1/app_releases")
    suspend fun getLatestAppReleases(
        @Query("select") select: String = "*",
        @Query("order") order: String = "version_code.desc,published_at.desc",
        @Query("limit") limit: Int = 1
    ): Response<List<AppReleaseDto>>

    // --- PRIVILEGED SERVER-SIDE ADMIN OPERATIONS ---
    @POST("rest/v1/rpc/admin_manage_user")
    suspend fun invokeAdminManageUserRpc(
        @Header("Authorization") bearer: String,
        @Body body: AdminManageUserRpcRequest
    ): Response<ResponseBody>

    @POST("rest/v1/rpc/send_admin_notification")
    suspend fun invokeSendAdminNotificationRpc(
        @Header("Authorization") bearer: String,
        @Body body: SendAdminNotificationRpcRequest
    ): Response<SendAdminNotificationRpcResponse>

    @POST("rest/v1/rpc/admin_update_user_rank")
    suspend fun invokeAdminUpdateUserRankRpc(
        @Header("Authorization") bearer: String,
        @Body body: AdminUpdateUserRankRpcRequest
    ): Response<ResponseBody>

    @POST("rest/v1/rpc/admin_manage_sector")
    suspend fun invokeAdminManageSectorRpc(
        @Header("Authorization") bearer: String,
        @Body body: AdminManageSectorRpcRequest
    ): Response<ResponseBody>

    @POST("rest/v1/rpc/admin_toggle_rank")
    suspend fun invokeAdminToggleRankRpc(
        @Header("Authorization") bearer: String,
        @Body body: AdminToggleRankRpcRequest
    ): Response<ResponseBody>

    @POST("rest/v1/rpc/admin_publish_app_release")
    suspend fun invokeAdminPublishAppReleaseRpc(
        @Header("Authorization") bearer: String,
        @Body body: AdminPublishAppReleaseRpcRequest
    ): Response<ResponseBody>

    @POST("rest/v1/rpc/update_own_profile")
    suspend fun invokeUpdateOwnProfileRpc(
        @Header("Authorization") bearer: String,
        @Body body: UpdateOwnProfileRpcRequest
    ): Response<ResponseBody>

    @POST("rest/v1/rpc/mark_notification_opened")
    suspend fun invokeMarkNotificationOpenedRpc(
        @Header("Authorization") bearer: String,
        @Body body: MarkNotificationOpenedRpcRequest
    ): Response<ResponseBody>

    @POST("functions/v1/admin-manage-user")
    suspend fun invokeAdminManageUser(
        @Header("Authorization") bearer: String,
        @Body body: AdminUserActionRequest
    ): Response<ResponseBody>

    // --- UNIFIED REALTIME CHAT SYSTEM ---
    @GET("rest/v1/chat_rooms")
    suspend fun getChatRooms(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "*",
        @Query("id") idFilter: String? = null,
        @Query("order") order: String = "last_message_at.desc"
    ): Response<List<ChatRoomDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/chat_rooms")
    suspend fun createChatRoom(
        @Header("Authorization") bearer: String,
        @Body body: CreateChatRoomDto
    ): Response<List<ChatRoomDto>>

    @Headers("Prefer: return=representation")
    @PATCH("rest/v1/chat_rooms")
    suspend fun updateChatRoom(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Body patch: Map<String, @JvmSuppressWildcards Any?>
    ): Response<List<ChatRoomDto>>

    @GET("rest/v1/chat_messages")
    suspend fun getChatMessages(
        @Header("Authorization") bearer: String,
        @Query("room_id") roomIdFilter: String,
        @Query("order") order: String = "created_at.asc"
    ): Response<List<ChatMessageDto>>

    @Headers("Prefer: return=representation")
    @POST("rest/v1/chat_messages")
    suspend fun sendChatMessage(
        @Header("Authorization") bearer: String,
        @Body body: CreateChatMessageDto
    ): Response<List<ChatMessageDto>>

    @POST("rest/v1/rpc/ensure_default_sti_team_room")
    suspend fun invokeEnsureDefaultStiTeamRoomRpc(
        @Header("Authorization") bearer: String
    ): Response<ResponseBody>
}
