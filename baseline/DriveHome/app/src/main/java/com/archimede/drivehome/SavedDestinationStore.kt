package com.archimede.drivehome

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class SavedDestination(val id: String, val label: String, val point: RoutePoint)

/** Explicit user-selected destinations only; no trip history. No backup, local authenticated encryption. */
internal class SavedDestinationStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "saved-destinations-v1"))
    private val keyName = "drivehome.saved-destinations.v1"
    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyName, null) as? SecretKey)?.let { return it }
        check(create) { "Saved destinations key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(keyName, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }
    @Synchronized fun load(): List<SavedDestination> {
        val bytes = try { file.openRead().use { input ->
            require(input.channel.size() <= 256 * 1024)
            input.readBytes()
        } } catch (e: java.io.FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return emptyList()
        }
        require(bytes.size >= 29 && bytes[0].toInt() == 1)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(1,13)))
        val array = JSONArray(String(cipher.doFinal(bytes.copyOfRange(13,bytes.size)), Charsets.UTF_8))
        require(array.length() <= 100)
        return List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val point = RoutePoint(item.getDouble("lat"),item.getDouble("lon"))
            require(point.valid())
            SavedDestination(item.getString("id"),item.getString("label"),point)
        }.also { require(it.map { p -> p.id }.distinct().size == it.size) }
    }
    @Synchronized fun put(id: String?, label: String, point: RoutePoint): List<SavedDestination> {
        require(point.valid() && label.isNotBlank())
        val newId = id ?: UUID.randomUUID().toString()
        val result = load().filterNot { it.id == newId } + SavedDestination(newId,label.take(160),point)
        write(result)
        return result
    }
    @Synchronized fun remove(id: String): List<SavedDestination> {
        val result = load().filterNot { it.id == id }
        write(result)
        return result
    }
    private fun write(places: List<SavedDestination>) {
        require(places.size <= 100)
        val data = JSONArray()
        places.forEach { p -> data.put(JSONObject().put("id",p.id).put("label",p.label)
            .put("lat",p.point.lat).put("lon",p.point.lon)) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(true))
        check(cipher.iv.size == 12)
        val bytes = byteArrayOf(1) + cipher.iv + cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8))
        val output = file.startWrite()
        try { output.write(bytes); file.finishWrite(output) }
        catch (e: Exception) { file.failWrite(output); throw e }
    }
}
