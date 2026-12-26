package `in`.saath.voice.data.remote

import com.google.gson.JsonObject
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

internal interface SpeechApi {
    @GET("health")
    suspend fun health(): JsonObject

    @POST("pairing-credential")
    suspend fun pair(@Header("X-Pairing-Code") code: String): JsonObject

    @GET("session")
    suspend fun session(@Header("X-Pairing-Credential") token: String): JsonObject

    @DELETE("session")
    suspend fun revoke(@Header("X-Pairing-Credential") token: String)

    @Multipart
    @POST("speech-to-text")
    suspend fun transcribe(
        @Header("X-Pairing-Credential") credential: String,
        @Part("language_code") language: RequestBody,
        @Part("model") model: RequestBody,
        @Part("mode") mode: RequestBody,
        @Part file: MultipartBody.Part
    ): JsonObject?

    @POST("text-to-speech")
    suspend fun synthesize(
        @Header("X-Pairing-Credential") credential: String,
        @Body body: JsonObject
    ): JsonObject?
}
