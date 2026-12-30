package com.workkit.workbench.feature.health

import android.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Exact Kotlin port of BPJS VClaim authentication header signing & AES-256-CBC decryption
 * matching `server.ts` (`/api/health/decrypt-bpjs`) and `src/components/BpjsVclaimExplorer.tsx`.
 */
object BpjsCrypto {

    fun generateTimestampSeconds(): String = (System.currentTimeMillis() / 1000L).toString()

    fun generateSignature(consId: String, secretKey: String, timestamp: String): String {
        val data = "$consId&$timestamp"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secretKey.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val raw = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    fun decryptResponse(
        consId: String,
        secretKey: String,
        timestamp: String,
        encryptedBase64: String,
    ): String {
        val keySeed = "$consId$secretKey$timestamp"
        val sha256 = MessageDigest.getInstance("SHA-256")
        val keyHash = sha256.digest(keySeed.toByteArray(Charsets.UTF_8))
        val iv = keyHash.copyOfRange(0, 16)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyHash, "AES"),
            IvParameterSpec(iv),
        )
        val encryptedBytes = Base64.decode(encryptedBase64, Base64.DEFAULT)
        val decrypted = String(cipher.doFinal(encryptedBytes), Charsets.UTF_8)
        return decompressFromEncodedUriComponent(decrypted) ?: decrypted
    }

    /**
     * Pure Kotlin LZ-String `decompressFromEncodedURIComponent` for BPJS VClaim payloads.
     */
    private const val KEY_STR = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+\$-"

    private fun getBaseValue(alphabet: String, c: Char): Int = alphabet.indexOf(c)

    fun decompressFromEncodedUriComponent(input: String?): String? {
        if (input == null) return ""
        if (input.isEmpty()) return null
        val normalized = input.replace(" ", "+")
        return decompress(normalized.length, 32) { idx ->
            getBaseValue(KEY_STR, normalized[idx])
        }
    }

    private fun decompress(length: Int, resetValue: Int, getNextValue: (Int) -> Int): String? {
        val dictionary = ArrayList<String>()
        var next: Int
        var enlargeIn = 4
        var dictSize = 4
        var numBits = 3
        var entry: String
        val result = StringBuilder()
        var w: String
        var c = ""
        var dataVal = getNextValue(0)
        var dataPosition = resetValue
        var dataIndex = 1

        for (i in 0 until 3) {
            dictionary.add(i.toChar().toString())
        }

        fun readBits(maxBits: Int): Int {
            var bits = 0
            var maxpower = 1 shl maxBits
            var power = 1
            while (power != maxpower) {
                val resb = dataVal and dataPosition
                dataPosition = dataPosition shr 1
                if (dataPosition == 0) {
                    dataPosition = resetValue
                    dataVal = if (dataIndex < length) getNextValue(dataIndex++) else 0
                }
                bits = bits or ((if (resb > 0) 1 else 0) * power)
                power = power shl 1
            }
            return bits
        }

        next = readBits(2)
        when (next) {
            0 -> c = readBits(8).toChar().toString()
            1 -> c = readBits(16).toChar().toString()
            2 -> return ""
        }
        dictionary.add(c)
        w = c
        result.append(w)

        while (true) {
            if (dataIndex > length) return ""
            val code = readBits(numBits)
            var cc = code
            when (cc) {
                0 -> {
                    dictionary.add(readBits(8).toChar().toString())
                    cc = dictSize++
                    enlargeIn--
                }
                1 -> {
                    dictionary.add(readBits(16).toChar().toString())
                    cc = dictSize++
                    enlargeIn--
                }
                2 -> return result.toString()
            }
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
            entry = when {
                cc < dictionary.size -> dictionary[cc]
                cc == dictSize -> w + w[0]
                else -> return null
            }
            result.append(entry)
            dictionary.add(w + entry[0])
            dictSize++
            enlargeIn--
            w = entry
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
        }
    }
}
