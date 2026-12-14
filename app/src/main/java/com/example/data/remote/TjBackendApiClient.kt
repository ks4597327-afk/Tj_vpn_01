package com.example.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

data class ApiUserProfileDto(
  val uid: String = "",
  val email: String? = null,
  val username: String = "",
  val photoURL: String? = null,
  val accountType: String = "free",
  val emailVerified: Boolean = false,
)

data class ApiSessionResponseDto(
  val ok: Boolean = false,
  val profile: ApiUserProfileDto? = null,
  val upgradedFromGuest: Boolean = false,
)

data class ApiDeviceDto(
  val deviceId: String = "",
  val deviceName: String = "",
  val platform: String = "android",
  val active: Boolean = true,
)

data class ApiCountryDto(
  val countryId: String = "",
  val name: String = "",
  val code: String = "",
  val continent: String = "",
  val flag: String = "",
  val enabled: Boolean = true,
)

data class ApiServerDto(
  val serverId: String = "",
  val countryId: String = "",
  val countryName: String = "",
  val city: String = "",
  val publicEndpoint: String = "",
  val protocol: String = "WIREGUARD",
  val status: String = "OFFLINE",
  val accessTier: String = "FREE",
)

data class ApiCountriesPageDto(val ok: Boolean = false, val items: List<ApiCountryDto> = emptyList())

data class ApiServersPageDto(val ok: Boolean = false, val items: List<ApiServerDto> = emptyList())

data class ApiDevicesListDto(val ok: Boolean = false, val items: List<ApiDeviceDto> = emptyList())

data class SessionSyncRequest(val username: String? = null)

data class UpdateProfileRequest(val username: String? = null, val photoURL: String? = null)

data class RegisterDeviceRequest(
  val deviceId: String,
  val deviceName: String,
  val platform: String = "android",
)

interface TjBackendApiService {
  @POST("api/v1/auth/session")
  suspend fun syncSession(
    @Header("Authorization") bearerToken: String,
    @Body body: SessionSyncRequest,
  ): ApiSessionResponseDto

  @PATCH("api/v1/users/me")
  suspend fun updateMe(
    @Header("Authorization") bearerToken: String,
    @Body body: UpdateProfileRequest,
  ): ApiSessionResponseDto

  @GET("api/v1/countries")
  suspend fun getCountries(
    @Query("page") page: Int = 1,
    @Query("limit") limit: Int = 50,
  ): ApiCountriesPageDto

  @GET("api/v1/servers")
  suspend fun getServers(
    @Query("page") page: Int = 1,
    @Query("limit") limit: Int = 50,
  ): ApiServersPageDto

  @GET("api/v1/devices")
  suspend fun getDevices(
    @Header("Authorization") bearerToken: String,
  ): ApiDevicesListDto

  @POST("api/v1/devices")
  suspend fun registerDevice(
    @Header("Authorization") bearerToken: String,
    @Body body: RegisterDeviceRequest,
  ): ApiDevicesListDto

  @DELETE("api/v1/devices/{deviceId}")
  suspend fun deleteDevice(
    @Header("Authorization") bearerToken: String,
    @Path("deviceId") deviceId: String,
  ): Map<String, Any>
}

object TjBackendApiFactory {
  fun createIfConfigured(baseUrl: String): TjBackendApiService? {
    val trimmed = baseUrl.trim()
    if (trimmed.isEmpty()) return null
    val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    val isAllowedUrl =
      normalized.startsWith("https://") ||
        normalized.startsWith("http://10.0.2.2") ||
        normalized.startsWith("http://127.0.0.1") ||
        normalized.startsWith("http://localhost")
    if (!isAllowedUrl) return null

    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    val client = OkHttpClient.Builder().build()
    return Retrofit.Builder()
      .baseUrl(normalized)
      .client(client)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(TjBackendApiService::class.java)
  }
}
