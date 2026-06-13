package com.gotohex.rdp.rdp.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * NTLM Authentication Helper
 * Implements NTLMv2 for NLA (Network Level Authentication) in RDP
 */
object NtlmHelper {

    private const val NTLM_SIGNATURE = "NTLMSSP\u0000"
    private const val NEGOTIATE_MESSAGE = 1
    private const val CHALLENGE_MESSAGE = 2
    private const val AUTHENTICATE_MESSAGE = 3

    // NTLM Negotiate Flags
    private const val NTLMSSP_NEGOTIATE_UNICODE = 0x00000001
    private const val NTLMSSP_NEGOTIATE_OEM = 0x00000002
    private const val NTLMSSP_REQUEST_TARGET = 0x00000004
    private const val NTLMSSP_NEGOTIATE_NTLM = 0x00000200
    private const val NTLMSSP_NEGOTIATE_EXTENDED_SESSIONSECURITY = 0x00080000
    private const val NTLMSSP_NEGOTIATE_TARGET_INFO = 0x00800000
    private const val NTLMSSP_NEGOTIATE_128 = 0x20000000
    private const val NTLMSSP_NEGOTIATE_KEY_EXCH = 0x40000000
    private const val NTLMSSP_NEGOTIATE_56 = 0x80000000.toInt()
    private const val NTLMSSP_NEGOTIATE_ALWAYS_SIGN = 0x00008000
    private const val NTLMSSP_NEGOTIATE_VERSION = 0x02000000

    fun buildNegotiateMessage(domain: String): ByteArray {
        val flags = (NTLMSSP_NEGOTIATE_UNICODE or
                NTLMSSP_REQUEST_TARGET or
                NTLMSSP_NEGOTIATE_NTLM or
                NTLMSSP_NEGOTIATE_EXTENDED_SESSIONSECURITY or
                NTLMSSP_NEGOTIATE_128 or
                NTLMSSP_NEGOTIATE_KEY_EXCH or
                NTLMSSP_NEGOTIATE_VERSION or
                NTLMSSP_NEGOTIATE_ALWAYS_SIGN)

        val buf = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(NTLM_SIGNATURE.toByteArray(Charsets.US_ASCII))
        buf.putInt(NEGOTIATE_MESSAGE)
        buf.putInt(flags)
        // Domain name fields (empty)
        buf.putShort(0); buf.putShort(0); buf.putInt(0)
        // Workstation fields (empty)
        buf.putShort(0); buf.putShort(0); buf.putInt(0)
        // Version
        buf.put(byteArrayOf(0x06, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x0F))

        return buf.array().copyOf(buf.position())
    }

    fun buildAuthenticateMessage(
        username: String,
        password: String,
        domain: String,
        serverChallenge: ByteArray
    ): ByteArray {
        val clientChallenge = generateClientChallenge()
        val ntHash = ntHash(password)
        val ntlmV2Hash = ntlmV2Hash(ntHash, username, domain)
        val timestamp = windowsTimestamp()

        // Build target info blob
        val targetInfo = buildTargetInfo(domain)
        val blob = buildNtlmV2Blob(clientChallenge, timestamp, targetInfo)
        val ntProofStr = computeNtProofStr(ntlmV2Hash, serverChallenge, blob)
        val ntResponse = ntProofStr + blob

        val domainBytes = domain.toByteArray(Charsets.UTF_16LE)
        val userBytes = username.toByteArray(Charsets.UTF_16LE)
        val workstationBytes = "HEXRDP".toByteArray(Charsets.UTF_16LE)
        val lmResponse = ByteArray(24) // LM response (empty for NTLMv2)

        val headerSize = 88
        val domainOff = headerSize
        val userOff = domainOff + domainBytes.size
        val workstationOff = userOff + userBytes.size
        val lmOff = workstationOff + workstationBytes.size
        val ntOff = lmOff + lmResponse.size
        val totalSize = ntOff + ntResponse.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(NTLM_SIGNATURE.toByteArray(Charsets.US_ASCII))
        buf.putInt(AUTHENTICATE_MESSAGE)

        // LM Response
        buf.putShort(lmResponse.size.toShort())
        buf.putShort(lmResponse.size.toShort())
        buf.putInt(lmOff)

        // NT Response
        buf.putShort(ntResponse.size.toShort())
        buf.putShort(ntResponse.size.toShort())
        buf.putInt(ntOff)

        // Domain
        buf.putShort(domainBytes.size.toShort())
        buf.putShort(domainBytes.size.toShort())
        buf.putInt(domainOff)

        // Username
        buf.putShort(userBytes.size.toShort())
        buf.putShort(userBytes.size.toShort())
        buf.putInt(userOff)

        // Workstation
        buf.putShort(workstationBytes.size.toShort())
        buf.putShort(workstationBytes.size.toShort())
        buf.putInt(workstationOff)

        // Session key (empty)
        buf.putShort(0); buf.putShort(0); buf.putInt(0)

        // Flags
        buf.putInt(NTLMSSP_NEGOTIATE_UNICODE or NTLMSSP_NEGOTIATE_NTLM or
                NTLMSSP_NEGOTIATE_EXTENDED_SESSIONSECURITY or NTLMSSP_NEGOTIATE_128)

        // Data
        buf.put(domainBytes)
        buf.put(userBytes)
        buf.put(workstationBytes)
        buf.put(lmResponse)
        buf.put(ntResponse)

        return buf.array()
    }

    private fun ntHash(password: String): ByteArray {
        val passwordBytes = password.toByteArray(Charsets.UTF_16LE)
        val md4 = MD4()
        return md4.digest(passwordBytes)
    }

    private fun ntlmV2Hash(ntHash: ByteArray, username: String, domain: String): ByteArray {
        val identity = (username.uppercase() + domain).toByteArray(Charsets.UTF_16LE)
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(ntHash, "HmacMD5"))
        return mac.doFinal(identity)
    }

    private fun computeNtProofStr(
        ntlmV2Hash: ByteArray,
        serverChallenge: ByteArray,
        blob: ByteArray
    ): ByteArray {
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(ntlmV2Hash, "HmacMD5"))
        mac.update(serverChallenge)
        return mac.doFinal(blob)
    }

    private fun buildNtlmV2Blob(
        clientChallenge: ByteArray,
        timestamp: Long,
        targetInfo: ByteArray
    ): ByteArray {
        val buf = ByteBuffer.allocate(28 + targetInfo.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(byteArrayOf(0x01, 0x01, 0x00, 0x00)) // Blob signature
        buf.putInt(0) // Reserved
        buf.putLong(timestamp)
        buf.put(clientChallenge)
        buf.putInt(0) // Reserved
        buf.put(targetInfo)
        return buf.array().copyOf(buf.position())
    }

    private fun buildTargetInfo(domain: String): ByteArray {
        val domainBytes = domain.toByteArray(Charsets.UTF_16LE)
        val buf = ByteBuffer.allocate(4 + domainBytes.size + 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0002) // MsvAvNbDomainName
        buf.putShort(domainBytes.size.toShort())
        buf.put(domainBytes)
        buf.putShort(0x0000) // MsvAvEOL
        buf.putShort(0)
        return buf.array().copyOf(buf.position())
    }

    private fun generateClientChallenge(): ByteArray {
        return java.security.SecureRandom().generateSeed(8)
    }

    private fun windowsTimestamp(): Long {
        // Windows FILETIME: 100-nanosecond intervals since January 1, 1601
        val epochDiff = 11644473600000L
        return (System.currentTimeMillis() + epochDiff) * 10000L
    }
}

/**
 * CredSSP (Credential Security Support Provider) helper
 * Wraps NTLM tokens in ASN.1/DER encoded TSRequest
 */
object CredSspHelper {

    fun buildTsRequest(ntlmToken: ByteArray): ByteArray {
        // TSRequest ::= SEQUENCE {
        //   version [0] INTEGER,
        //   negoTokens [1] SEQUENCE OF SEQUENCE { negoToken [0] OCTET STRING },
        // }
        val negoToken = derOctetString(ntlmToken)
        val innerSeq = derSequence(derSequence(derTagged(0, negoToken)))
        val negoTokensField = derTagged(1, innerSeq)
        val versionField = derTagged(0, derInteger(6))
        val tsRequestContent = versionField + negoTokensField
        val tsRequest = derSequence(tsRequestContent)

        // Wrap with length prefix for CredSSP stream
        val buf = ByteBuffer.allocate(4 + tsRequest.size)
        buf.putInt(tsRequest.size)
        buf.put(tsRequest)
        return buf.array()
    }

    fun extractNtlmChallenge(tsResponse: ByteArray): ByteArray {
        // Parse TSRequest response to extract NTLM challenge
        if (tsResponse.size < 8) return ByteArray(8)
        // Skip 4-byte length prefix, then parse DER to find OCTET STRING
        var offset = 4
        while (offset < tsResponse.size - 2) {
            if (tsResponse[offset] == 0x04.toByte()) {
                val len = tsResponse[offset + 1].toInt() and 0xFF
                if (offset + 2 + len <= tsResponse.size) {
                    return tsResponse.copyOfRange(offset + 2, offset + 2 + len)
                }
            }
            offset++
        }
        return ByteArray(8) // fallback empty challenge
    }

    private fun derTagged(tag: Int, content: ByteArray): ByteArray {
        val header = byteArrayOf((0xA0 or tag).toByte())
        return header + derLength(content.size) + content
    }

    private fun derSequence(content: ByteArray): ByteArray {
        return byteArrayOf(0x30) + derLength(content.size) + content
    }

    private fun derOctetString(data: ByteArray): ByteArray {
        return byteArrayOf(0x04) + derLength(data.size) + data
    }

    private fun derInteger(value: Int): ByteArray {
        return byteArrayOf(0x02, 0x01, value.toByte())
    }

    private fun derLength(length: Int): ByteArray {
        return when {
            length < 0x80 -> byteArrayOf(length.toByte())
            length < 0x100 -> byteArrayOf(0x81.toByte(), length.toByte())
            else -> byteArrayOf(0x82.toByte(), (length shr 8).toByte(), (length and 0xFF).toByte())
        }
    }
}

/**
 * MD4 implementation (required for NTLM - not in standard Java crypto)
 */
class MD4 {
    private var a = 0x67452301
    private var b = 0xEFCDAB89.toInt()
    private var c = 0x98BADCFE.toInt()
    private var d = 0x10325476

    fun digest(input: ByteArray): ByteArray {
        val padded = pad(input)
        val words = IntArray(padded.size / 4)
        ByteBuffer.wrap(padded).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(words)

        var aa = a; var bb = b; var cc = c; var dd = d

        var i = 0
        while (i < words.size) {
            val chunk = words.copyOfRange(i, i + 16)
            val savedA = aa; val savedB = bb; val savedC = cc; val savedD = dd

            // Round 1
            for (j in 0..15) {
                val k = intArrayOf(0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15)[j]
                val s = intArrayOf(3,7,11,19,3,7,11,19,3,7,11,19,3,7,11,19)[j]
                val f = (bb and cc) or (bb.inv() and dd)
                val temp = aa + f + chunk[k]
                aa = dd; dd = cc; cc = bb; bb = rotateLeft(temp, s)
            }
            // Round 2
            for (j in 0..15) {
                val k = intArrayOf(0,4,8,12,1,5,9,13,2,6,10,14,3,7,11,15)[j]
                val s = intArrayOf(3,5,9,13,3,5,9,13,3,5,9,13,3,5,9,13)[j]
                val f = (bb and cc) or (bb and dd) or (cc and dd)
                val temp = aa + f + chunk[k] + 0x5A827999
                aa = dd; dd = cc; cc = bb; bb = rotateLeft(temp, s)
            }
            // Round 3
            for (j in 0..15) {
                val k = intArrayOf(0,8,4,12,2,10,6,14,1,9,5,13,3,11,7,15)[j]
                val s = intArrayOf(3,9,11,15,3,9,11,15,3,9,11,15,3,9,11,15)[j]
                val f = bb xor cc xor dd
                val temp = aa + f + chunk[k] + 0x6ED9EBA1
                aa = dd; dd = cc; cc = bb; bb = rotateLeft(temp, s)
            }

            aa += savedA; bb += savedB; cc += savedC; dd += savedD
            i += 16
        }

        val result = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        result.putInt(aa); result.putInt(bb); result.putInt(cc); result.putInt(dd)
        return result.array()
    }

    private fun pad(input: ByteArray): ByteArray {
        val bitLen = input.size.toLong() * 8
        val padLen = if ((input.size % 64) < 56) 56 - (input.size % 64) else 120 - (input.size % 64)
        val result = ByteArray(input.size + padLen + 8)
        input.copyInto(result)
        result[input.size] = 0x80.toByte()
        ByteBuffer.wrap(result, result.size - 8, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(bitLen)
        return result
    }

    private fun rotateLeft(x: Int, n: Int) = (x shl n) or (x ushr (32 - n))
}
