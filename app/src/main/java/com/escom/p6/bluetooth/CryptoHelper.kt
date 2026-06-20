package com.escom.p6.bluetooth

import android.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Utilidades de cifrado AES-128-CBC y hash SHA-256.
 * Usadas en Ejercicio 2 (archivos) y Ejercicio 3 (navegador).
 *
 * Clave compartida fija entre los dos dispositivos de la práctica.
 * En producción se haría un intercambio de clave (DH/RSA), pero para
 * la práctica esta clave simétrica cumple el requisito de cifrado.
 */
object CryptoHelper {

    // Clave AES-128 (16 bytes) y IV fijos — identificadores de la app
    private val SECRET_KEY = "ESCOM_IPN_P6_KEY".toByteArray(Charsets.UTF_8)  // 16 bytes
    private val INIT_VECTOR = "ESCOM_IV_16BYTES".toByteArray(Charsets.UTF_8) // 16 bytes

    private val secretKeySpec  = SecretKeySpec(SECRET_KEY,  "AES")
    private val ivParameterSpec = IvParameterSpec(INIT_VECTOR)

    // ──────── Cifrado ────────

    /** Cifra bytes con AES-128-CBC. Devuelve los bytes cifrados. */
    fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKeySpec, ivParameterSpec)
        return cipher.doFinal(data)
    }

    /** Descifra bytes cifrados con AES-128-CBC. */
    fun decrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, secretKeySpec, ivParameterSpec)
        return cipher.doFinal(data)
    }

    // ──────── Integridad ────────

    /** Calcula el hash SHA-256 de los datos y lo devuelve como hex string (64 chars). */
    fun sha256(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(data).joinToString("") { "%02x".format(it) }
    }

    /** Verifica que los datos coincidan con el hash esperado. */
    fun verify(data: ByteArray, expectedHash: String): Boolean =
        sha256(data) == expectedHash

    // ──────── Utilidades ────────

    /** Convierte ByteArray a Base64 para incluir en cabeceras de texto. */
    fun toBase64(data: ByteArray): String =
        Base64.encodeToString(data, Base64.NO_WRAP)

    /** Convierte Base64 a ByteArray. */
    fun fromBase64(str: String): ByteArray =
        Base64.decode(str, Base64.NO_WRAP)
}
