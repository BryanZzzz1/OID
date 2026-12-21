package com.qrlink.app

import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.Inflater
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
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado de extremo a extremo de OID (lado app). Debe coincidir con public/cifrado.js:
 *  ECDH P-256 (clave efímera de la app + clave pública de la pantalla) -> HKDF-SHA256 -> AES-256-GCM.
 *  info = "OID-v1" + pubWeb(65) + pubApp(65); código de verificación = "OID-SAS" + pubWeb + pubApp (4 primeros bytes mod 10000).
 *  IV de 12 bytes, etiqueta de 128 bits, datos adicionales = "OID" + código de sesión.
 * Solo usa clases estándar de Java para poder probarse en el PC.
 */
object Cifrado {
    class Sobre(val pub: String, val iv: String, val ct: String, val sas: String, val clave: ByteArray = ByteArray(0))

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

    /** HKDF-SHA256 del secreto ECDH: clave AES-256 y código de verificación de 4 dígitos. Igual en los dos extremos (public/cifrado.js oidDerivar). */
    private fun derivar(secreto: ByteArray, pubWeb: ByteArray, pubApp: ByteArray): Pair<ByteArray, String> {
        val prk = hmac(ByteArray(32), secreto)                                          // HKDF-extract (sal de 32 ceros)
        val clave = hmac(prk, "OID-v1".toByteArray() + pubWeb + pubApp + byteArrayOf(1)) // HKDF-expand, 32 bytes
        val sasB = hmac(prk, "OID-SAS".toByteArray() + pubWeb + pubApp + byteArrayOf(1))
        val n = ((sasB[0].toLong() and 0xFF) shl 24) or ((sasB[1].toLong() and 0xFF) shl 16) or ((sasB[2].toLong() and 0xFF) shl 8) or (sasB[3].toLong() and 0xFF)
        return Pair(clave, (n % 10000).toString().padStart(4, '0'))
    }

    private fun puntoPublico(raw: ByteArray) = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(
        ECPoint(BigInteger(1, raw.copyOfRange(1, 33)), BigInteger(1, raw.copyOfRange(33, 65))), curva))

    // ---------- Móvil que muestra el marcador (recibe). Es el papel que hace la pantalla web ----------
    class Receptor(val priv: java.security.PrivateKey, val pubRaw: ByteArray) { val pub: String get() = Base64.getEncoder().encodeToString(pubRaw) }
    class RecibidoSesion(val meta: ByteArray, val datos: ByteArray, val sas: String, val clave: ByteArray = ByteArray(0))

    /** Par de claves nuevo para una sesión; la privada no sale del teléfono. */
    fun nuevoReceptor(): Receptor {
        val par = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val w = (par.public as ECPublicKey).w
        return Receptor(par.private, byteArrayOf(4) + fijo32(w.affineX) + fijo32(w.affineY))
    }

    /** Descifra el sobre que mandó otro móvil (o la web) a esta sesión. Lanza excepción si no autentica. */
    fun descifrarSesion(r: Receptor, codigo: Int, pubAppB64: String, ivB64: String, ctB64: String): RecibidoSesion {
        val d = Base64.getDecoder()
        val pubApp = d.decode(pubAppB64)
        require(pubApp.size == 65 && pubApp[0] == 4.toByte()) { "clave" }
        val secreto = KeyAgreement.getInstance("ECDH").apply { init(r.priv); doPhase(puntoPublico(pubApp), true) }.generateSecret()
        val (clave, sas) = derivar(secreto, r.pubRaw, pubApp)
        val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(clave, "AES"), GCMParameterSpec(128, d.decode(ivB64)))
            updateAAD("OID$codigo".toByteArray())
        }
        val pt = cifra.doFinal(d.decode(ctB64))
        val n = ((pt[0].toInt() and 0xFF) shl 24) or ((pt[1].toInt() and 0xFF) shl 16) or ((pt[2].toInt() and 0xFF) shl 8) or (pt[3].toInt() and 0xFF)
        require(n >= 0 && n <= pt.size - 4) { "formato" }
        return RecibidoSesion(pt.copyOfRange(4, 4 + n), pt.copyOfRange(4 + n, pt.size), sas, clave)
    }

    fun cifrar(pubWebB64: String, codigo: Int, plano: ByteArray, azar: SecureRandom = SecureRandom()): Sobre {
        val pubWeb = Base64.getDecoder().decode(pubWebB64)
        require(pubWeb.size == 65 && pubWeb[0] == 4.toByte()) { "Clave de la pantalla no válida" }

        val gen = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        val par = gen.generateKeyPair()
        val w = (par.public as ECPublicKey).w
        val pubApp = byteArrayOf(4) + fijo32(w.affineX) + fijo32(w.affineY)

        val par2 = puntoPublico(pubWeb)
        val secreto = KeyAgreement.getInstance("ECDH").apply { init(par.private); doPhase(par2, true) }.generateSecret()

        val (clave, sas) = derivar(secreto, pubWeb, pubApp)

        val iv = ByteArray(12).also { azar.nextBytes(it) }
        val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(clave, "AES"), GCMParameterSpec(128, iv))
            updateAAD("OID$codigo".toByteArray())
        }
        val e = Base64.getEncoder()
        return Sobre(e.encodeToString(pubApp), e.encodeToString(iv), e.encodeToString(cifra.doFinal(plano)), sas, clave)
    }

    // ---------- Web -> móvil (código largo). Debe coincidir con public/cifrado.js ----------
    const val ALFABETO = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    /** Quita espacios y guiones y pasa a mayúsculas. Devuelve null si no es un código válido (10 caracteres del alfabeto). */
    fun normalizarCodigo(t: String): String? {
        val c = t.uppercase().filter { !it.isWhitespace() && it != '-' }
        return if (c.length == 10 && c.all { it in ALFABETO }) c else null
    }

    class Oferta(val id: String, val llave: ByteArray)

    /** PBKDF2-HMAC-SHA256(código, "OID-oferta", 200000, 48 bytes): 16 de identificador (hex) + 32 de clave AES. */
    fun derivarOferta(codigo: String): Oferta {
        val b = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(codigo.toCharArray(), "OID-oferta".toByteArray(), 200000, 384)).encoded
        return Oferta(b.copyOfRange(0, 16).joinToString("") { "%02x".format(it) }, b.copyOfRange(16, 48))
    }

    /** Código nuevo de 10 caracteres (50 bits) para ofrecer algo desde el móvil. */
    fun codigoNuevo(azar: SecureRandom = SecureRandom()): String {
        val r = ByteArray(10).also { azar.nextBytes(it) }
        return String(CharArray(10) { ALFABETO[r[it].toInt() and 31] })
    }

    /** "ABCDE-FGHIJ" */
    fun formatoCodigo(c: String) = c.take(5) + "-" + c.drop(5)

    class Sobre2(val id: String, val iv: String, val ct: String)

    /** Móvil -> web/móvil: cifra con la clave que sale del código largo (mismo esquema que public/cifrado.js oidCifrarOferta). */
    fun cifrarOferta(codigo: String, plano: ByteArray, azar: SecureRandom = SecureRandom()): Sobre2 {
        val of = derivarOferta(codigo)
        val iv = ByteArray(12).also { azar.nextBytes(it) }
        val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(of.llave, "AES"), GCMParameterSpec(128, iv))
            updateAAD("OID-oferta".toByteArray())
        }
        val e = Base64.getEncoder()
        return Sobre2(of.id, e.encodeToString(iv), e.encodeToString(cifra.doFinal(plano)))
    }

    class Recibido(val meta: ByteArray, val datos: ByteArray)

    // ---------- Recibir escaneando el marcador de quien envía ----------
    // El que recibe escanea el marcador (sesión del que envía), manda un "quiero recibir" cifrado con ECDH y los dos ya comparten una clave.
    // El que envía, tras confirmar la verificación de 4 dígitos, deja el envío como oferta bajo un identificador derivado de esa clave.

    /** Identificador (32 hex) de la oferta que el emisor deja para esa clave compartida. */
    fun idPull(clave: ByteArray): String = hmac(clave, "OID-pull".toByteArray()).copyOf(16).joinToString("") { "%02x".format(it) }

    /** Cifra un envío con la clave compartida; mismo formato de sobre que las ofertas por código. Devuelve (iv, ct) en base64. */
    fun cifrarConClave(clave: ByteArray, plano: ByteArray, azar: SecureRandom = SecureRandom()): Pair<String, String> {
        val iv = ByteArray(12).also { azar.nextBytes(it) }
        val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(clave, "AES"), GCMParameterSpec(128, iv))
            updateAAD("OID-oferta".toByteArray())
        }
        val e = Base64.getEncoder()
        return Pair(e.encodeToString(iv), e.encodeToString(cifra.doFinal(plano)))
    }

    /** Descifra un sobre de la web. Lanza excepción si el código no es el correcto o el sobre fue manipulado. */
    fun descifrarOferta(oferta: Oferta, ivB64: String, ctB64: String): Recibido {
        val d = Base64.getDecoder()
        val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(oferta.llave, "AES"), GCMParameterSpec(128, d.decode(ivB64)))
            updateAAD("OID-oferta".toByteArray())
        }
        val pt = cifra.doFinal(d.decode(ctB64))
        val n = ((pt[0].toInt() and 0xFF) shl 24) or ((pt[1].toInt() and 0xFF) shl 16) or ((pt[2].toInt() and 0xFF) shl 8) or (pt[3].toInt() and 0xFF)
        require(n >= 0 && n <= pt.size - 4) { "formato" }
        return Recibido(pt.copyOfRange(4, 4 + n), pt.copyOfRange(4 + n, pt.size))
    }
}

/**
 * Archivos grandes (hasta ~50 MB): compresión deflate opcional + trozos de 2 MB cifrados con AES-256-GCM. Debe coincidir con public/cifrado.js.
 * Cada trozo: IV de 12 bytes, etiqueta de 128 bits, datos adicionales = "OID-trozo:" + id + ":" + i. La clave de los trozos viaja
 * dentro del sobre cifrado de extremo a extremo (el manifiesto); el servidor solo guarda trozos cifrados.
 * Todo se hace en flujo: nunca hay más de unos pocos MB en memoria.
 */
object Grande {
    const val TROZO = 2_000_000
    private val YA_COMPRIMIDO = Regex("\\.(jpe?g|png|gif|webp|avif|heic|mp[34]|m4[av]|mkv|mov|avi|webm|ogg|opus|aac|flac|zip|rar|7z|gz|bz2|xz|zst|apk|aab|jar|docx|xlsx|pptx|odt|pdf)$", RegexOption.IGNORE_CASE)

    fun conviene(nombre: String, tipo: String) = !YA_COMPRIMIDO.containsMatchIn(nombre) && !Regex("^(image|video|audio)/").containsMatchIn(tipo)

    class Resumen(val trozos: Int, val sha256: String, val original: Long, val comprimido: Boolean)

    private fun gcm(modo: Int, clave: ByteArray, iv: ByteArray, id: String, i: Int) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(modo, SecretKeySpec(clave, "AES"), GCMParameterSpec(128, iv))
            updateAAD("OID-trozo:$id:$i".toByteArray())
        }

    fun cifrarTrozo(clave: ByteArray, id: String, i: Int, datos: ByteArray, largo: Int, azar: SecureRandom = SecureRandom()): Pair<String, String> {
        val iv = ByteArray(12).also { azar.nextBytes(it) }
        val e = Base64.getEncoder()
        return Pair(e.encodeToString(iv), e.encodeToString(gcm(Cipher.ENCRYPT_MODE, clave, iv, id, i).doFinal(datos, 0, largo)))
    }

    fun descifrarTrozo(clave: ByteArray, id: String, i: Int, ivB64: String, ctB64: String): ByteArray {
        val d = Base64.getDecoder()
        return gcm(Cipher.DECRYPT_MODE, clave, d.decode(ivB64), id, i).doFinal(d.decode(ctB64))
    }

    /** Lee [entrada], calcula su SHA-256, la comprime si se pide y sube cada trozo cifrado con [subir](i, iv, ct). Falla si supera [maximo] bytes. */
    fun enviarFlujo(entrada: InputStream, comprimir: Boolean, clave: ByteArray, id: String, maximo: Long,
                    subir: (Int, String, String) -> Unit, progreso: (Long) -> Unit = {}): Resumen {
        val sha = MessageDigest.getInstance("SHA-256")
        val trozo = ByteArray(TROZO); var lleno = 0; var i = 0; var original = 0L
        fun vaciar() { if (lleno == 0) return; val (iv, ct) = cifrarTrozo(clave, id, i, trozo, lleno); subir(i, iv, ct); i++; lleno = 0 }
        fun poner(b: ByteArray, n: Int) { var p = 0; while (p < n) { val k = minOf(n - p, TROZO - lleno); System.arraycopy(b, p, trozo, lleno, k); lleno += k; p += k; if (lleno == TROZO) vaciar() } }
        val defl = Deflater(6, true); val sal = ByteArray(65536); val buf = ByteArray(65536)
        try {
            while (true) {
                val n = entrada.read(buf); if (n < 0) break
                original += n; if (original > maximo) throw IllegalStateException("El archivo supera el máximo de ${maximo / 1_000_000} MB.")
                sha.update(buf, 0, n); progreso(original)
                if (!comprimir) poner(buf, n)
                else { defl.setInput(buf, 0, n); while (!defl.needsInput()) { val k = defl.deflate(sal); if (k > 0) poner(sal, k) } }
            }
            if (comprimir) { defl.finish(); while (!defl.finished()) { val k = defl.deflate(sal); if (k > 0) poner(sal, k) } }
            vaciar()
        } finally { defl.end() }
        return Resumen(i, sha.digest().joinToString("") { "%02x".format(it) }, original, comprimir)
    }

    /** Descarga y descifra los [n] trozos en orden, descomprime si hace falta, escribe en [salida] y devuelve el SHA-256 de lo escrito. */
    fun recibirFlujo(n: Int, id: String, clave: ByteArray, comprimido: Boolean, descargar: (Int) -> Pair<String, String>,
                     tope: Long, salida: OutputStream, progreso: (Int, Int) -> Unit = { _, _ -> }): Pair<String, Long> {
        require(n in 1..40 && Regex("^[0-9a-f]{32}$").matches(id)) { "manifiesto" }
        val sha = MessageDigest.getInstance("SHA-256"); var total = 0L
        val inf = Inflater(true); val sal = ByteArray(65536)
        try {
            for (i in 0 until n) {
                progreso(i, n)
                val (iv, ct) = descargar(i)
                val p = descifrarTrozo(clave, id, i, iv, ct)
                if (!comprimido) { total += p.size; if (total > tope) throw java.io.IOException("El archivo es más grande de lo que declaró quien lo envía"); salida.write(p); sha.update(p) }
                else {
                    inf.setInput(p)
                    while (!inf.needsInput() && !inf.finished()) { val k = inf.inflate(sal); if (k > 0) { total += k; if (total > tope) throw java.io.IOException("El archivo se expande más de lo que declaró quien lo envía"); salida.write(sal, 0, k); sha.update(sal, 0, k) } }
                }
            }
        } finally { inf.end() }
        return Pair(sha.digest().joinToString("") { "%02x".format(it) }, total)
    }
}
