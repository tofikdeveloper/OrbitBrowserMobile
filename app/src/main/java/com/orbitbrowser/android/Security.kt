package com.orbitbrowser.android

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One saved sign-in. The password is sealed with a key that never leaves the Android keystore. */
data class Login(val id: String, val origin: String, val user: String, val secret: String, val created: Long, val used: Long)

object Lock {
    private val authenticators: Int
        get() = if (Build.VERSION.SDK_INT >= 30) Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
        else Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL

    /** The phone has a screen lock (fingerprint, face, PIN, pattern or password). */
    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Asks for the fingerprint or the screen lock. Without any screen lock there is
     * nothing to ask for, so it goes ahead (Settings explains how to add one).
     */
    fun ask(activity: FragmentActivity, title: String, onOk: () -> Unit) {
        if (!available(activity)) {
            onOk()
            return
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(activity.getString(R.string.lock_subtitle))
            .setAllowedAuthenticators(authenticators)
            .build()
        runCatching { prompt.authenticate(info) }.onFailure { onOk() }
    }
}

/** Saved passwords (passwords.json); only sealed secrets are written to disk. */
class Vault(context: Context) {
    private val file = File(context.filesDir, "passwords.json")
    val logins = mutableStateListOf<Login>()
    val never = mutableStateListOf<String>()

    init {
        runCatching {
            val o = JSONObject(file.readText())
            val a = o.getJSONArray("logins")
            for (i in 0 until a.length()) {
                val x = a.getJSONObject(i)
                logins.add(Login(x.getString("id"), x.getString("origin"), x.optString("user"), x.getString("secret"), x.optLong("created"), x.optLong("used")))
            }
            val n = o.optJSONArray("never") ?: JSONArray()
            for (i in 0 until n.length()) never.add(n.getString(i))
        }
    }

    private fun save() {
        val o = JSONObject()
            .put("logins", JSONArray().apply {
                logins.forEach {
                    put(JSONObject().put("id", it.id).put("origin", it.origin).put("user", it.user).put("secret", it.secret).put("created", it.created).put("used", it.used))
                }
            })
            .put("never", JSONArray(never.toList()))
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(file)
        }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun seal(text: String): String? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }.getOrNull()

    fun open(login: Login): String? = runCatching {
        val raw = Base64.decode(login.secret, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12))
    }.getOrNull()

    fun forOrigin(origin: String) = logins.filter { it.origin == origin }.sortedByDescending { it.used }

    /** Saved as is, or the password of an existing login is changed. Returns false when sealing failed. */
    fun put(origin: String, user: String, pass: String): Boolean {
        val secret = seal(pass) ?: return false
        val now = System.currentTimeMillis()
        val i = logins.indexOfFirst { it.origin == origin && it.user == user }
        if (i >= 0) logins[i] = logins[i].copy(secret = secret, used = now)
        else logins.add(Login(UUID.randomUUID().toString(), origin, user, secret, now, now))
        save()
        return true
    }

    /** Same login and the same password: nothing to ask. */
    fun knows(origin: String, user: String, pass: String): Boolean =
        logins.any { it.origin == origin && it.user == user && open(it) == pass }

    fun hasUser(origin: String, user: String) = logins.any { it.origin == origin && it.user == user }

    fun used(login: Login) {
        val i = logins.indexOfFirst { it.id == login.id }
        if (i >= 0) {
            logins[i] = logins[i].copy(used = System.currentTimeMillis())
            save()
        }
    }

    fun edit(login: Login, user: String, pass: String?) {
        val i = logins.indexOfFirst { it.id == login.id }
        if (i < 0) return
        val secret = if (pass.isNullOrEmpty()) login.secret else seal(pass) ?: return
        logins[i] = login.copy(user = user.trim().take(200), secret = secret)
        save()
    }

    fun delete(login: Login) {
        logins.removeAll { it.id == login.id }
        save()
    }

    fun clear() {
        logins.clear()
        save()
    }

    fun neverFor(origin: String) {
        if (origin !in never) never.add(origin)
        save()
    }

    fun allow(origin: String) {
        never.remove(origin)
        save()
    }

    companion object {
        private const val ALIAS = "orbit-passwords"
    }
}
