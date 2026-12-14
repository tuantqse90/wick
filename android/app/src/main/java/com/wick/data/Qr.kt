package com.wick.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/** Reading a token or a payment code out of what the camera or the clipboard holds. */
object Qr {
    private val ADDRESS = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")
    private val SPL = Regex("spl-token=([1-9A-HJ-NP-Za-km-z]{32,44})")

    /** Every Solana address in a text. A Solana Pay link names its token after spl-token=, so that one goes first. */
    fun mintsIn(text: String): List<String> =
        (listOfNotNull(SPL.find(text)?.groupValues?.get(1)) + ADDRESS.findAll(text).map { it.value }).distinct().take(4)

    private val EMV = Regex("^000201[\\x20-\\x7E]+6304[0-9A-Fa-f]{4}$")

    /**
     * True for a merchant payment code: the EMVCo format behind VietQR, QR Ph, PromptPay, QRIS and Pix.
     * It starts 000201 and ends with 6304 and a CRC-16 of everything before it, so a look alike does not pass.
     */
    fun isPayCode(text: String): Boolean {
        val s = text.trim()
        if (s.length !in 40..1200 || !EMV.matches(s)) return false
        var c = 0xFFFF
        for (ch in s.dropLast(4)) {
            c = c xor (ch.code shl 8)
            repeat(8) { c = if (c and 0x8000 != 0) ((c shl 1) xor 0x1021) and 0xFFFF else (c shl 1) and 0xFFFF }
        }
        return "%04X".format(c) == s.takeLast(4).uppercase()
    }

    /** Finds a QR code in one camera frame, given only its brightness plane. Dark on light or light on dark. */
    fun read(luma: ByteArray, width: Int, height: Int): String? {
        val reader = MultiFormatReader().apply { setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)) }
        val src = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
        return try { reader.decodeWithState(BinaryBitmap(HybridBinarizer(src))).text }
        catch (e: Exception) { try { reader.decodeWithState(BinaryBitmap(HybridBinarizer(src.invert()))).text } catch (e: Exception) { null } }
    }
}
