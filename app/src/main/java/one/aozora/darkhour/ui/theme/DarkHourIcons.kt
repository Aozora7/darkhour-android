package one.aozora.darkhour.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Local Material Outlined vector icons replacing the `material-icons-extended` artifact.
 */
internal object DarkHourIcons {
    val Bedtime: ImageVector by lazy {
        outlinedIcon("Bedtime") {
            moveTo(9.27f, 4.49f)
            curveToRelative(-1.63f, 7.54f, 3.75f, 12.41f, 7.66f, 13.8f)
            curveTo(15.54f, 19.38f, 13.81f, 20.0f, 12.0f, 20.0f)
            curveToRelative(-4.41f, 0.0f, -8.0f, -3.59f, -8.0f, -8.0f)
            curveTo(4.0f, 8.55f, 6.2f, 5.6f, 9.27f, 4.49f)
            moveTo(11.99f, 2.01f)
            curveTo(6.4f, 2.01f, 2.0f, 6.54f, 2.0f, 12.0f)
            curveToRelative(0.0f, 5.52f, 4.48f, 10.0f, 10.0f, 10.0f)
            curveToRelative(3.71f, 0.0f, 6.93f, -2.02f, 8.66f, -5.02f)
            curveToRelative(-7.51f, -0.25f, -12.09f, -8.43f, -8.32f, -14.97f)
            curveTo(12.22f, 2.01f, 12.11f, 2.01f, 11.99f, 2.01f)
            lineTo(11.99f, 2.01f)
            close()
        }
    }

    val QueryStats: ImageVector by lazy {
        outlinedIcon("QueryStats") {
            moveTo(19.88f, 18.47f)
            curveToRelative(0.44f, -0.7f, 0.7f, -1.51f, 0.7f, -2.39f)
            curveToRelative(0.0f, -2.49f, -2.01f, -4.5f, -4.5f, -4.5f)
            reflectiveCurveToRelative(-4.5f, 2.01f, -4.5f, 4.5f)
            reflectiveCurveToRelative(2.01f, 4.5f, 4.49f, 4.5f)
            curveToRelative(0.88f, 0.0f, 1.7f, -0.26f, 2.39f, -0.7f)
            lineTo(21.58f, 23.0f)
            lineTo(23.0f, 21.58f)
            lineTo(19.88f, 18.47f)
            close()
            moveTo(16.08f, 18.58f)
            curveToRelative(-1.38f, 0.0f, -2.5f, -1.12f, -2.5f, -2.5f)
            curveToRelative(0.0f, -1.38f, 1.12f, -2.5f, 2.5f, -2.5f)
            reflectiveCurveToRelative(2.5f, 1.12f, 2.5f, 2.5f)
            curveTo(18.58f, 17.46f, 17.46f, 18.58f, 16.08f, 18.58f)
            close()
            moveTo(15.72f, 10.08f)
            curveToRelative(-0.74f, 0.02f, -1.45f, 0.18f, -2.1f, 0.45f)
            lineToRelative(-0.55f, -0.83f)
            lineToRelative(-3.8f, 6.18f)
            lineToRelative(-3.01f, -3.52f)
            lineToRelative(-3.63f, 5.81f)
            lineTo(1.0f, 17.0f)
            lineToRelative(5.0f, -8.0f)
            lineToRelative(3.0f, 3.5f)
            lineTo(13.0f, 6.0f)
            curveTo(13.0f, 6.0f, 15.72f, 10.08f, 15.72f, 10.08f)
            close()
            moveTo(18.31f, 10.58f)
            curveToRelative(-0.64f, -0.28f, -1.33f, -0.45f, -2.05f, -0.49f)
            curveToRelative(0.0f, 0.0f, 5.12f, -8.09f, 5.12f, -8.09f)
            lineTo(23.0f, 3.18f)
            lineTo(18.31f, 10.58f)
            close()
        }
    }

    val EventNote: ImageVector by lazy {
        outlinedIcon("EventNote", autoMirror = true) {
            moveTo(19.0f, 3.0f)
            horizontalLineToRelative(-1.0f)
            lineTo(18.0f, 1.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(2.0f)
            lineTo(8.0f, 3.0f)
            lineTo(8.0f, 1.0f)
            lineTo(6.0f, 1.0f)
            verticalLineToRelative(2.0f)
            lineTo(5.0f, 3.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(21.0f, 5.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(19.0f, 19.0f)
            lineTo(5.0f, 19.0f)
            lineTo(5.0f, 9.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(10.0f)
            close()
            moveTo(5.0f, 7.0f)
            lineTo(5.0f, 5.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(2.0f)
            lineTo(5.0f, 7.0f)
            close()
            moveTo(7.0f, 11.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(2.0f)
            lineTo(7.0f, 13.0f)
            close()
            moveTo(7.0f, 15.0f)
            horizontalLineToRelative(7.0f)
            verticalLineToRelative(2.0f)
            lineTo(7.0f, 17.0f)
            close()
        }
    }

    val Hotel: ImageVector by lazy {
        outlinedIcon("Hotel") {
            moveTo(7.0f, 14.0f)
            curveToRelative(1.66f, 0.0f, 3.0f, -1.34f, 3.0f, -3.0f)
            reflectiveCurveTo(8.66f, 8.0f, 7.0f, 8.0f)
            reflectiveCurveToRelative(-3.0f, 1.34f, -3.0f, 3.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(7.0f, 10.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
            reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
            reflectiveCurveToRelative(-1.0f, -0.45f, -1.0f, -1.0f)
            reflectiveCurveToRelative(0.45f, -1.0f, 1.0f, -1.0f)
            close()
            moveTo(19.0f, 7.0f)
            horizontalLineToRelative(-8.0f)
            verticalLineToRelative(8.0f)
            lineTo(3.0f, 15.0f)
            lineTo(3.0f, 5.0f)
            lineTo(1.0f, 5.0f)
            verticalLineToRelative(15.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(18.0f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-9.0f)
            curveToRelative(0.0f, -2.21f, -1.79f, -4.0f, -4.0f, -4.0f)
            close()
            moveTo(21.0f, 15.0f)
            horizontalLineToRelative(-8.0f)
            lineTo(13.0f, 9.0f)
            horizontalLineToRelative(6.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, 0.9f, 2.0f, 2.0f)
            verticalLineToRelative(4.0f)
            close()
        }
    }

    val Nightlight: ImageVector by lazy {
        outlinedIcon("Nightlight") {
            moveTo(14.0f, 4.0f)
            curveToRelative(0.34f, 0.0f, 0.68f, 0.02f, 1.01f, 0.07f)
            curveTo(13.1f, 6.23f, 12.0f, 9.05f, 12.0f, 12.0f)
            reflectiveCurveToRelative(1.1f, 5.77f, 3.01f, 7.93f)
            curveTo(14.68f, 19.98f, 14.34f, 20.0f, 14.0f, 20.0f)
            curveToRelative(-4.41f, 0.0f, -8.0f, -3.59f, -8.0f, -8.0f)
            reflectiveCurveTo(9.59f, 4.0f, 14.0f, 4.0f)
            moveTo(14.0f, 2.0f)
            curveTo(8.48f, 2.0f, 4.0f, 6.48f, 4.0f, 12.0f)
            reflectiveCurveToRelative(4.48f, 10.0f, 10.0f, 10.0f)
            curveToRelative(1.82f, 0.0f, 3.53f, -0.5f, 5.0f, -1.35f)
            curveToRelative(-2.99f, -1.73f, -5.0f, -4.95f, -5.0f, -8.65f)
            reflectiveCurveToRelative(2.01f, -6.92f, 5.0f, -8.65f)
            curveTo(17.53f, 2.5f, 15.82f, 2.0f, 14.0f, 2.0f)
            lineTo(14.0f, 2.0f)
            close()
        }
    }

    val Tune: ImageVector by lazy {
        outlinedIcon("Tune") {
            moveTo(3.0f, 17.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(-2.0f)
            lineTo(3.0f, 17.0f)
            close()
            moveTo(3.0f, 5.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(10.0f)
            lineTo(13.0f, 5.0f)
            lineTo(3.0f, 5.0f)
            close()
            moveTo(13.0f, 21.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(-8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(2.0f)
            close()
            moveTo(7.0f, 9.0f)
            verticalLineToRelative(2.0f)
            lineTo(3.0f, 11.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(2.0f)
            lineTo(9.0f, 9.0f)
            lineTo(7.0f, 9.0f)
            close()
            moveTo(21.0f, 13.0f)
            verticalLineToRelative(-2.0f)
            lineTo(11.0f, 11.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(10.0f)
            close()
            moveTo(15.0f, 9.0f)
            horizontalLineToRelative(2.0f)
            lineTo(17.0f, 7.0f)
            horizontalLineToRelative(4.0f)
            lineTo(21.0f, 5.0f)
            horizontalLineToRelative(-4.0f)
            lineTo(17.0f, 3.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(6.0f)
            close()
        }
    }

    val ExpandLess: ImageVector by lazy {
        outlinedIcon("ExpandLess") {
            moveTo(12.0f, 8.0f)
            lineToRelative(-6.0f, 6.0f)
            lineToRelative(1.41f, 1.41f)
            lineTo(12.0f, 10.83f)
            lineToRelative(4.59f, 4.58f)
            lineTo(18.0f, 14.0f)
            lineToRelative(-6.0f, -6.0f)
            close()
        }
    }

    val ExpandMore: ImageVector by lazy {
        outlinedIcon("ExpandMore") {
            moveTo(16.59f, 8.59f)
            lineTo(12.0f, 13.17f)
            lineTo(7.41f, 8.59f)
            lineTo(6.0f, 10.0f)
            lineToRelative(6.0f, 6.0f)
            lineToRelative(6.0f, -6.0f)
            lineToRelative(-1.41f, -1.41f)
            close()
        }
    }

    private fun outlinedIcon(
        name: String,
        autoMirror: Boolean = false,
        pathBuilder: PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).path(
        fill = SolidColor(Color.Black),
        fillAlpha = 1f,
        stroke = null,
        strokeAlpha = 1f,
        strokeLineWidth = 1f,
        strokeLineCap = StrokeCap.Butt,
        strokeLineJoin = StrokeJoin.Bevel,
        strokeLineMiter = 1f,
        pathFillType = PathFillType.NonZero,
        pathBuilder = pathBuilder,
    ).build()
}
