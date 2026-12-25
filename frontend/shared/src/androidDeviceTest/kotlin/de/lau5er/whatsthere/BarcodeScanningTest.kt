package de.lau5er.whatsthere

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import de.lau5er.whatsthere.ui.scan.scannerOptions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

// The bundled ML Kit model reads product codes with the app's settings (the camera itself needs a device).
@RunWith(AndroidJUnit4::class)
class BarcodeScanningTest {
    private fun ean13(code: String): Bitmap {
        val l = listOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
        val g = listOf("0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001", "0001001", "0010111")
        val r = listOf("1110010", "1100110", "1101100", "1000010", "1011100", "1001110", "1010000", "1000100", "1001000", "1110100")
        val parity = listOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")
        val d = code.map { it - '0' }
        val bits = "101" + (1..6).joinToString("") { (if (parity[d[0]][it - 1] == 'L') l else g)[d[it]] } +
            "01010" + (7..12).joinToString("") { r[d[it]] } + "101"
        val module = 4
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val left = (640 - bits.length * module) / 2
        bits.forEachIndexed { i, b ->
            if (b == '1') for (x in left + i * module until left + (i + 1) * module) for (y in 120 until 360) bitmap.setPixel(x, y, Color.BLACK)
        }
        return bitmap
    }

    @Test
    fun readsAnEan13() {
        val scanner = BarcodeScanning.getClient(scannerOptions)
        val codes = Tasks.await(scanner.process(InputImage.fromBitmap(ean13("3017620422003"), 0)), 30, TimeUnit.SECONDS)
        assertEquals(listOf("3017620422003"), codes.map { it.rawValue })
        scanner.close()
    }
}
