package com.qrlink.app

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado de extremo a extremo de OID (lado app). Debe coincidir con public/cifrado.js:
 *  ECDH P-256 (clave efímera de la app + clave pública de la pantalla) -> HKDF-SHA256 -> AES-256-GCM.
 *  info = "OID-v1" + pubWeb(65) + pubApp(65); código de verificación = "OID-SAS" + pubWeb + pubApp (4 primeros bytes mod 10000).
 *  IV de 12 bytes, etiqueta de 128 bits, datos adicionales = "OID" + código de sesión.
 * Solo usa clases estándar de Java para poder probarse en el PC.
 */
object Cifrado {
    class Sobre(val pub: String, val iv: String, val ct: String, val sas: String)

    private val curva: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java)
    }

    private fun fijo32(b: BigInteger): ByteArray {
        val a = b.toByteArray()
        return when {
            a.size == 32 -> a
            a.size > 32 -> a.copyOfRange(a.size - 32, a.size)
            else -> ByteArray(32 - a.size) + a
        }
    }

    private fun hmac(clave: ByteArray, datos: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(clave, "HmacSHA256")) }.doFinal(datos)

    /** [4 bytes longitud N, big-endian][N bytes de metadatos JSON][datos del archivo, si hay] */
    fun empaquetar(meta: ByteArray, datos: ByteArray = ByteArray(0)): ByteArray {
        val n = meta.size
        return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + meta + datos
    }

    fun cifrar(pubWebB64: String, codigo: Int, plano: ByteArray, azar: SecureRandom = SecureRandom()): Sobre {
        val pubWeb = Base64.getDecoder().decode(pubWebB64)
        require(pubWeb.size == 65 && pubWeb[0] == 4.toByte()) { "Clave de la pantalla no válida" }

        val gen = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        val par = gen.generateKeyPair()
        val w = (par.public as ECPublicKey).w
        val pubApp = byteArrayOf(4) + fijo32(w.affineX) + fijo32(w.affineY)

        val punto = ECPoint(BigInteger(1, pubWeb.copyOfRange(1, 33)), BigInteger(1, pubWeb.copyOfRange(33, 65)))
        val par2 = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(punto, curva))
        val secreto = KeyAgreement.getInstance("ECDH").apply { init(par.private); doPhase(par2, true) }.generateSecret()

        val prk = hmac(ByteArray(32), secreto)                                          // HKDF-extract (sal de 32 ceros)
        val clave = hmac(prk, "OID-v1".toByteArray() + pubWeb + pubApp + byteArrayOf(1)) // HKDF-expand, 32 bytes
        val sasB = hmac(prk, "OID-SAS".toByteArray() + pubWeb + pubApp + byteArrayOf(1))
        val n = ((sasB[0].toLong() and 0xFF) shl 24) or ((sasB[1].toLong() and 0xFF) shl 16) or ((sasB[2].toLong() and 0xFF) shl 8) or (sasB[3].toLong() and 0xFF)
        val sas = (n % 10000).toString().padStart(4, '0')

        val iv = ByteArray(12).also { azar.nextBytes(it) }
        val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(clave, "AES"), GCMParameterSpec(128, iv))
            updateAAD("OID$codigo".toByteArray())
        }
        val e = Base64.getEncoder()
        return Sobre(e.encodeToString(pubApp), e.encodeToString(iv), e.encodeToString(cifra.doFinal(plano)), sas)
    }
}
