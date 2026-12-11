package com.loanly.app.scan

import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.loanly.app.data.CardNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Runs the same on-device text reader the scanner uses on a picture of a test card (the public
 * Visa test number 4111 1111 1111 1111), straight and tilted, and checks what Budgee keeps.
 */
@RunWith(AndroidJUnit4::class)
class CardScanDeviceTest {
    private fun card(): Bitmap {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        return ctx.assets.open("test-card.png").use(BitmapFactory::decodeStream)
    }

    private var seen = ""

    private fun scan(bitmap: Bitmap, rotation: Int = 0): ScannedCard? {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, rotation)), 30, TimeUnit.SECONDS)
            seen = text.cardText()
            return CardScan.read(seen)
        } finally {
            recognizer.close()
        }
    }

    @Test
    fun readsAStraightCard() {
        val c = scan(card())
        assertNotNull(c)
        assertEquals("1111", c!!.last4)
        assertEquals(CardNetwork.VISA, c.network)
        assertEquals("HDFC Bank", c.issuer)
        assertEquals("Regalia", c.name)
    }

    @Test
    fun readsATiltedCardHeldSideways() {
        val src = card()
        // Tilted 8 degrees, and turned the way the camera sensor delivers a portrait frame.
        val tilted = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(-90f + 8f) }, true)
        val c = scan(tilted, rotation = 90)
        assertNotNull("Read: " + seen.replace('\n', '|'), c)
        assertEquals("1111", c!!.last4)
        assertEquals(CardNetwork.VISA, c.network)
    }

    @Test
    fun tiltedTheOtherWay() {
        val src = card()
        val tilted = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(-9f) }, true)
        val c = scan(tilted)
        assertNotNull("Read: " + seen.replace('\n', '|'), c)
        assertEquals("1111", c!!.last4)
    }
}
