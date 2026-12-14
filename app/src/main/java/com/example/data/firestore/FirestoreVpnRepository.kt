package com.example.data.firestore

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.R
import com.example.data.remote.RegisterDeviceRequest
import com.example.data.remote.SessionSyncRequest
import com.example.data.remote.TjBackendApiFactory
import com.example.data.remote.TjBackendApiService
import com.example.domain.model.DeviceRecord
import com.example.domain.model.ServerNode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class FirestoreVpnRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
  private val api: TjBackendApiService? = TjBackendApiFactory.createIfConfigured(BuildConfig.TJ_API_BASE_URL),
) {
  constructor(context: Context) : this(
    db =
      FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
      )
  )

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
  }

  private fun deriveDeviceId(): String {
    val raw = "${Build.BRAND}_${Build.MODEL}_${Build.DEVICE}"
      .lowercase(Locale.US)
      .replace(Regex("[^a-z0-9_-]"), "_")
      .take(48)
    return "android_${raw.ifBlank { "device" }}"
  }

  suspend fun upsertUserProfileOnSignIn(
    user: FirebaseUser,
    preferredUsername: String? = null,
  ): Result<FirestoreUserProfile> {
    val path = "users/${user.uid}"
    return try {
      val uid = requireUserId()
      check(uid == user.uid) { "Authenticated user mismatch; refusing cross-user write." }
      val docRef = db.collection("users").document(uid)
      val snap = docRef.get().await()

      val defaultName =
        preferredUsername?.trim()?.takeIf { it.length >= 2 }
          ?: user.displayName?.trim()?.takeIf { it.length >= 2 }
          ?: user.email?.substringBefore("@")?.takeIf { it.length >= 2 }
          ?: "TJUser_${uid.take(6)}"

      if (!snap.exists()) {
        val profile =
          FirestoreUserProfile(
            uid = uid,
            email = user.email,
            username = defaultName.take(40),
            photoURL = user.photoUrl?.toString()?.take(500),
            accountType = if (user.isAnonymous) "guest" else "free",
            emailVerified = user.isEmailVerified,
          )
        docRef.set(profile.toCreateMap()).await()
      } else {
        val existingType = snap.getString("accountType") ?: "free"
        val nextType =
          if (existingType == "guest" && !user.isAnonymous) "free" else existingType
        val updates =
          mutableMapOf<String, Any>(
            "emailVerified" to user.isEmailVerified,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        user.email?.let { updates["email"] = it }
        user.photoUrl?.toString()?.take(500)?.let { updates["photoURL"] = it }
        if (nextType != existingType) {
          updates["accountType"] = nextType
          updates["username"] = defaultName.take(40)
        }
        docRef.update(updates).await()
      }

      // Sync optional backend session if deployed URL is configured
      val backend = api
      if (backend != null) {
        val idToken = runCatching { user.getIdToken(false).await().token }.getOrNull()
        if (!idToken.isNullOrBlank()) {
          runCatching { backend.syncSession("Bearer $idToken", SessionSyncRequest(defaultName.take(40))) }
        }
      }

      val freshSnap = docRef.get().await()
      val loaded =
        freshSnap.toObject(
          FirestoreUserProfile::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        ) ?: FirestoreUserProfile(uid = uid, username = defaultName)
      Result.success(loaded)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeUserProfile(userId: String): Flow<FirestoreUserProfile?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user profile observation." }
    val path = "users/$uid"
    emitAll(
      db.collection("users")
        .document(uid)
        .snapshots()
        .map { snapshot ->
          snapshot.toObject(
            FirestoreUserProfile::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val fsErr =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          if (auth.currentUser?.uid == uid) {
            handleFirestoreError(fsErr ?: error, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  fun observeSubscription(userId: String): Flow<FirestoreSubscription?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user subscription observation." }
    val path = "subscriptions/$uid"
    emitAll(
      db.collection("subscriptions")
        .document(uid)
        .snapshots()
        .map { snapshot ->
          snapshot.toObject(
            FirestoreSubscription::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val fsErr =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          // Subscription document may be created lazily by backend/admin; return null cleanly if absent
          if (fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            emit(null)
            return@catch
          }
          if (auth.currentUser?.uid == uid) {
            handleFirestoreError(fsErr ?: error, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  fun observeDevices(userId: String): Flow<List<DeviceRecord>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Refusing cross-user device observation." }
    val currentId = deriveDeviceId()
    val path = "users/$uid/devices"
    emitAll(
      db.collection("users")
        .document(uid)
        .collection("devices")
        .snapshots()
        .map { snap ->
          snap
            .toObjects(
              FirestoreDevice::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            .map { dev ->
              DeviceRecord(
                deviceId = dev.deviceId.ifBlank { dev.id },
                deviceName = dev.deviceName,
                osVersion = "Platform: ${dev.platform}",
                publicKeyFingerprint = null,
                isCurrentDevice = (dev.deviceId == currentId || dev.id == currentId),
              )
            }
        }
        .catch { error ->
          val fsErr =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          if (auth.currentUser?.uid == uid) {
            handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun registerCurrentDevice(userId: String): Result<DeviceRecord> {
    val deviceId = deriveDeviceId()
    val path = "users/$userId/devices/$deviceId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user device registration." }
      val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" }.take(100)
      val docRef = db.collection("users").document(uid).collection("devices").document(deviceId)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        val model =
          FirestoreDevice(
            deviceId = deviceId,
            deviceName = deviceName,
            platform = "android",
            active = true,
          )
        docRef.set(model.toCreateMap()).await()
      } else {
        docRef.update(
            mapOf(
              "deviceName" to deviceName,
              "active" to true,
              "lastSeenAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      val backendOnReg = api
      if (backendOnReg != null) {
        val token = runCatching { auth.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
        if (!token.isNullOrBlank()) {
          runCatching { backendOnReg.registerDevice("Bearer $token", RegisterDeviceRequest(deviceId, deviceName)) }
        }
      }
      Result.success(
        DeviceRecord(
          deviceId = deviceId,
          deviceName = deviceName,
          osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
          publicKeyFingerprint = null,
          isCurrentDevice = true,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteDevice(userId: String, deviceId: String): Result<Unit> {
    val path = "users/$userId/devices/$deviceId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Refusing cross-user device deletion." }
      require(deviceId.isNotBlank()) { "Device ID cannot be blank." }
      db.collection("users").document(uid).collection("devices").document(deviceId).delete().await()
      val backendOnDel = api
      if (backendOnDel != null) {
        val token = runCatching { auth.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
        if (!token.isNullOrBlank()) {
          runCatching { backendOnDel.deleteDevice("Bearer $token", deviceId) }
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun updateUsername(userId: String, username: String): Result<Unit> {
    val path = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId)
      val clean = username.trim()
      require(clean.length in 2..40) { "Username must be 2 to 40 characters." }
      db.collection("users")
        .document(uid)
        .update(mapOf("username" to clean, "updatedAt" to FieldValue.serverTimestamp()))
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observeCountries(): Flow<List<FirestoreCountry>> = flow {
    requireUserId()
    val path = "countries"
    emitAll(
      db.collection(path)
        .whereEqualTo("enabled", true)
        .snapshots()
        .map { snap -> snap.toObjects(FirestoreCountry::class.java) }
        .catch { error ->
          val fsErr =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (fsErr == null && error is CancellationException) throw error
          if (auth.currentUser != null) {
            handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeHealthyServers(): Flow<List<ServerNode>> = flow {
    requireUserId()
    val countriesFlow = observeCountries()
    val serversFlow =
      db.collection("servers")
        .whereEqualTo("status", "HEALTHY")
        .snapshots()
        .map { snap ->
          snap.toObjects(
            FirestoreServer::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
    emitAll(
      combine(countriesFlow, serversFlow) { countries, servers ->
        val continentByCountryId = countries.associate { it.id to it.continent }
        servers.map { srv ->
          val continent = continentByCountryId[srv.countryId] ?: "Global"
          srv.toDomainNode(continent)
        }
      }.catch { error ->
        val fsErr =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && error is CancellationException) throw error
        if (auth.currentUser != null) {
          handleFirestoreError(fsErr ?: error, OperationType.LIST, "servers")
        }
        throw error
      }
    )
  }
}
