package com.loanly.app.scan

import com.google.mlkit.vision.text.Text
import kotlin.math.atan2

/**
 * The reader's result as rows of words in the order they sit on the card. The text stays in
 * memory and is dropped after [CardScan.read]; it is never stored or logged.
 */
fun Text.cardText(): String {
    val lines = textBlocks.flatMap { it.lines }
    // Positions and tilt both come from the corner points, so they are in the same coordinates
    // whichever way the camera frame was turned.
    val pieces = lines.flatMap { line ->
        line.elements.mapNotNull { e ->
            val p = e.cornerPoints?.takeIf { it.size == 4 } ?: return@mapNotNull null
            val h = kotlin.math.hypot((p[3].x - p[0].x).toDouble(), (p[3].y - p[0].y).toDouble()).toFloat()
            CardScan.Piece(e.text, p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat(), h)
        }
    }
    // The card's tilt: the median slope of the lines' top edges.
    val angles = lines.mapNotNull { l ->
        val p = l.cornerPoints ?: return@mapNotNull null
        if (p.size < 2) null else Math.toDegrees(atan2((p[1].y - p[0].y).toDouble(), (p[1].x - p[0].x).toDouble())).toFloat()
    }.sorted()
    return CardScan.rows(pieces, angles.getOrElse(angles.size / 2) { 0f })
}
