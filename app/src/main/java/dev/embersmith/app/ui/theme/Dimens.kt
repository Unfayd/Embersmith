package dev.embersmith.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * 4px grid. Anything not listed here should still land on a multiple of 4.
 */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val huge = 40.dp
    val giant = 48.dp
}

object Radius {
    val keycap = 6.dp
    val control = 10.dp
    val card = 12.dp
    val panel = 16.dp
    val sheet = 20.dp
}

val EmbersmithShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.keycap),
    small = RoundedCornerShape(Radius.control),
    medium = RoundedCornerShape(Radius.card),
    large = RoundedCornerShape(Radius.panel),
    extraLarge = RoundedCornerShape(Radius.sheet),
)

object Size {
    val icon = 18.dp
    val iconBox = 20.dp
    val touch = 44.dp
    val topBar = 56.dp
    val row = 64.dp
    val control = 36.dp
    val dot = 6.dp
}
