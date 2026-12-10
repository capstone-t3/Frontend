package com.example.capstone.data.remote

import com.example.capstone.BuildConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * 앱에서 쓰는 백엔드 API.
 * (/api/v1/... 는 워치·재생기·Redis 워커가 호출하는 API라 여기엔 없음. AI 서버(FastAPI)는 EC2 내부 전용이라 직접 호출 안 함)
 */
interface CapstoneApi {

    // ── 아이 프로필 ──
    @POST("children")
    suspend fun createChild(@Body body: ChildRequest): ChildCreateResponse

    @GET("children/{childId}")
    suspend fun getChild(@Path("childId") childId: Long): ChildProfileResponse

    @PATCH("children/{childId}")
    suspend fun updateChild(@Path("childId") childId: Long, @Body body: ChildRequest): ChildProfileResponse

    @GET("children/{childId}/events")
    suspend fun getChildEvents(@Path("childId") childId: Long): List<EventListResponse>

    // ── 관찰 세션 ──
    @POST("children/{childId}/sessions")
    suspend fun startSession(@Path("childId") childId: Long): SessionResponse

    @PATCH("children/{childId}/sessions/{sessionId}/end")
    suspend fun endSession(@Path("childId") childId: Long, @Path("sessionId") sessionId: Long): SessionResponse

    @GET("sessions/{sessionId}")
    suspend fun getSession(@Path("sessionId") sessionId: Long): SessionStatusResponse

    @GET("sessions/{sessionId}/events")
    suspend fun getSessionEvents(@Path("sessionId") sessionId: Long): List<EventListResponse>

    @POST("sessions/{sessionId}/events")
    suspend fun createEvent(@Path("sessionId") sessionId: Long, @Body body: EventCreateRequest): EventDetailResponse

    // ── 감지 직전 녹음 확보 요청 (서버 감지 → 폰 → 워치) ──
    /** 아직 처리 안 된(PENDING) 녹음 확보 요청. 없으면 [] */
    @GET("sessions/{sessionId}/capture-requests")
    suspend fun getCaptureRequests(@Path("sessionId") sessionId: Long): List<CaptureRequestResponse>

    /** 워치 녹음 확보 결과 보고. 같은 내용 재전송은 괜찮고, 다른 결과로 덮어쓰면 409 */
    @POST("sessions/{sessionId}/capture-requests/{requestId}/ack")
    suspend fun ackCaptureRequest(
        @Path("sessionId") sessionId: Long,
        @Path("requestId") requestId: Long,
        @Body body: CaptureAck,
    ): CaptureRequestResponse

    // ── 감지 이벤트 ──
    @GET("events/{eventId}")
    suspend fun getEvent(@Path("eventId") eventId: Long): EventDetailResponse

    /** 04: 힘들어 보여요(DISTRESS_CONFIRMED) / 아니에요(FALSE_ALARM) */
    @POST("events/{eventId}/confirmation")
    suspend fun confirmEvent(@Path("eventId") eventId: Long, @Body body: EventConfirmationRequest): EventDetailResponse

    /** 06: 보호자가 말/글로 보충한 상황 */
    @PATCH("events/{eventId}/context")
    suspend fun updateContext(@Path("eventId") eventId: Long, @Body body: EventContextUpdateRequest): EventDetailResponse

    @Multipart
    @PATCH("events/{eventId}/context")
    suspend fun updateContextAudio(@Path("eventId") eventId: Long, @Part file: MultipartBody.Part): EventDetailResponse

    /** 06: AI가 정리한 상황이 맞는지 */
    @POST("events/{eventId}/context/confirmation")
    suspend fun confirmSituation(@Path("eventId") eventId: Long, @Body body: SituationConfirmationRequest): EventDetailResponse

    // ── 감지 직전 녹음 ──
    @Multipart
    @POST("events/{eventId}/audio")
    suspend fun uploadIncidentAudio(
        @Path("eventId") eventId: Long,
        @Part file: MultipartBody.Part,
        @Query("clipStartOffsetMs") clipStartOffsetMs: Long,
    ): EventDetailResponse

    /** 감지 전후 녹음 파일 + 녹음 구간 정보 (metadata 는 [ApiClient.jsonPart] 로 만든다) */
    @Multipart
    @POST("events/{eventId}/audio/recordings")
    suspend fun uploadIncidentRecording(
        @Path("eventId") eventId: Long,
        @Part file: MultipartBody.Part,
        @Part("metadata") metadata: RequestBody,
    ): EventDetailResponse

    /**
     * 06 "건너뛰기": 보호자 설명 없이 저장된 전사·환경음으로 상황 초안을 만든다 (본문 없음).
     * 녹음 처리만으로는 상황 초안이 생기지 않아서, 이걸 부르지 않으면 가이드 생성이 409.
     */
    @POST("events/{eventId}/audio/situation")
    suspend fun createAudioSituation(@Path("eventId") eventId: Long): EventDetailResponse

    @GET("events/{eventId}/audio")
    suspend fun getIncidentAudio(@Path("eventId") eventId: Long): AiRecordResponse

    /** 하이라이트 구간 다시 계산 (최신 상황 정리의 인용 근거 반영). 응답은 감지 직전 녹음 레코드 */
    @POST("events/{eventId}/audio/highlight/refresh")
    suspend fun refreshAudioHighlight(@Path("eventId") eventId: Long): AiRecordResponse

    @POST("events/{eventId}/audio/retry")
    suspend fun retryIncidentAudio(@Path("eventId") eventId: Long): EventDetailResponse

    /** 녹음에서 분석한 주변 환경 소리 결과 (형식이 정해지지 않은 JSON) */
    @GET("events/{eventId}/audio/environment")
    suspend fun getEnvironmentalAudio(@Path("eventId") eventId: Long): JsonElement

    @POST("events/{eventId}/audio/environment/retry")
    suspend fun retryEnvironmentalAudio(@Path("eventId") eventId: Long): EventDetailResponse

    // ── 대응 가이드 (07/08) ──
    @GET("events/{eventId}/guidance")
    suspend fun getGuidance(@Path("eventId") eventId: Long): GuidanceResponse

    /** 가이드 생성 요청. regenerate=true 면 이미 있어도 새로 만든다 */
    @POST("events/{eventId}/guidance")
    suspend fun generateGuidance(
        @Path("eventId") eventId: Long,
        @Query("regenerate") regenerate: Boolean = false,
    ): GuidanceResponse

    /** 맞춤 후보 도움 평가. 다시 보내면 기존 평가를 수정 */
    @PUT("events/{eventId}/guidance/candidates/{candidateId}/rating")
    suspend fun rateCandidate(
        @Path("eventId") eventId: Long,
        @Path("candidateId") candidateId: Long,
        @Body body: CandidateRatingRequest,
    )

    /** 가이드 생성 작업 상태 (PROCESSING / COMPLETED / FAILED) */
    @GET("events/{eventId}/guidance/generation")
    suspend fun getGuidanceGeneration(@Path("eventId") eventId: Long): GenerationResponse

    // ── 대응 결과 (09) ──
    @POST("events/{eventId}/feedback")
    suspend fun submitFeedback(@Path("eventId") eventId: Long, @Body body: FeedbackTextRequest): FeedbackResponse

    @Multipart
    @POST("events/{eventId}/feedback")
    suspend fun submitFeedbackAudio(@Path("eventId") eventId: Long, @Part file: MultipartBody.Part): FeedbackResponse

    @GET("events/{eventId}/feedback")
    suspend fun getLatestFeedback(@Path("eventId") eventId: Long): FeedbackResponse
}

object ApiClient {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true // 빈 목록도 보내야 PATCH 에서 "모두 삭제"가 반영됨
        coerceInputValues = true
    }

    val jsonMediaType = "application/json".toMediaType()

    /** multipart 안에 JSON 파트로 넣을 본문 */
    inline fun <reified T> jsonPart(value: T): RequestBody =
        json.encodeToString(value).toRequestBody(jsonMediaType)

    val api: CapstoneApi by lazy {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS) // AI 처리 응답이 느릴 수 있음
            .apply {
                if (BuildConfig.DEBUG) {
                    addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BODY })
                }
            }
            .build()

        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(okHttp)
            .addConverterFactory(json.asConverterFactory(jsonMediaType))
            .build()
            .create(CapstoneApi::class.java)
    }
}
