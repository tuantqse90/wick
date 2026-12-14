package com.wick

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.wick.data.Qr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The scanner's pure parts: finding a QR code in a camera frame, finding token addresses in its text, and telling a bank's payment code apart. */
class QrTest {
    private val skr = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
    private val usdc = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

    /** A camera frame's brightness plane with a QR code drawn somewhere on a grey wall. */
    private fun frame(text: String, inverted: Boolean = false, w: Int = 640, h: Int = 480, side: Int = 260, left: Int = 210, top: Int = 90): ByteArray {
        val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side)
        val wall = if (inverted) 40 else 150
        val luma = ByteArray(w * h) { ((wall + (it * 31 % 9)).coerceIn(0, 255)).toByte() }
        for (y in 0 until side) for (x in 0 until side) {
            val dark = bits[x, y] != inverted
            luma[(top + y) * w + left + x] = (if (dark) 18 else 236).toByte()
        }
        return luma
    }

    @Test fun readsAnAddressFromAFrame() = assertEquals(skr, Qr.read(frame(skr), 640, 480))
    @Test fun readsALightCodeOnDark() = assertEquals(skr, Qr.read(frame(skr, inverted = true), 640, 480))
    @Test fun readsASolanaPayLink() {
        val link = "solana:9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM?amount=1&spl-token=$usdc"
        assertEquals(link, Qr.read(frame(link, side = 330, left = 150, top = 70), 640, 480))
    }
    @Test fun seesNothingInAnEmptyFrame() = assertNull(Qr.read(ByteArray(640 * 480) { 120 }, 640, 480))

    @Test fun findsAPlainAddress() = assertEquals(listOf(skr), Qr.mintsIn(skr))
    @Test fun putsTheSolanaPayTokenFirst() {
        val found = Qr.mintsIn("solana:9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM?amount=1&spl-token=$usdc")
        assertEquals(usdc, found.first())
        assertEquals(2, found.size)
    }
    @Test fun findsAnAddressInsideALink() = assertEquals(listOf(skr), Qr.mintsIn("https://www.geckoterminal.com/solana/tokens/$skr?utm=x"))
    // ---- payment codes
    private val vietQr = "00020101021238600010A00000072701300006970407011697040000000000180208QRIBFTTA53037045802VN63047A5B"

    @Test fun knowsABankPaymentCode() = assertTrue(Qr.isPayCode(vietQr))
    @Test fun knowsOneWithAnAmount() = assertTrue(Qr.isPayCode("00020101021238600010A00000072701300006970407011697040000000000180208QRIBFTTA53037045405850005802VN6304E02F"))
    @Test fun knowsPromptPayQrisAndQrPh() = assertTrue(
        listOf(
            "00020101021129390016A000000677010111031500499900028850553037645802TH5914BAAN KAFE TEST6007BANGKOK63043C74",
            "00020101021126660014ID.CO.QRIS.WWW01189360091530000000010215ID10200000000010303UMI5204581253033605802ID5916WARUNG KOPI TEST6007JAKARTA6304675A",
            "00020101021127580012com.p2pqrpay0111GXCHPHM2XXX0208999644030411091700000005204601653036085802PH5914SARI SARI TEST6006MANILA63046286",
        ).all { Qr.isPayCode(it) },
    )
    @Test fun refusesACodeWithABrokenChecksum() = assertTrue(!Qr.isPayCode(vietQr.dropLast(1) + "C"))
    @Test fun refusesACodeThatWasEdited() = assertTrue(!Qr.isPayCode(vietQr.replace("0018", "0019")))
    @Test fun aTokenAddressIsNotAPaymentCode() = assertTrue(!Qr.isPayCode(skr) && !Qr.isPayCode("solana:9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM?amount=1&spl-token=$usdc"))
    @Test fun readsAPaymentCodeFromAFrame() = assertEquals(vietQr, Qr.read(frame(vietQr, side = 360, left = 140, top = 60), 640, 480))

    @Test fun findsNothingInPlainWords() = assertTrue(Qr.mintsIn("hello world, nothing to see").isEmpty())
}
