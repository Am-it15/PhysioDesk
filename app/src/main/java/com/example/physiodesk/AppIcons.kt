package com.example.physiodesk

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Outline icons from the Figma Make design (Lucide style, 1.7 stroke on a 24 grid). Tint them with Icon(tint = ...). */
object AppIcons {
    val Home: ImageVector by lazy { outline("Home", "M3 10.5 12 3l9 7.5", "M5 9.5V21h14V9.5M9 21v-7h6v7") }
    val Users: ImageVector by lazy { outline("Users", "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2", "M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0", "M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75") }
    val Wallet: ImageVector by lazy { outline("Wallet", "M3 6.5A2.5 2.5 0 0 1 5.5 4H19v16H5.5A2.5 2.5 0 0 1 3 17.5z", "M3 7h16M15 11h6v5h-6a2.5 2.5 0 0 1 0-5z") }
    val User: ImageVector by lazy { outline("User", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0", "M4 21a8 8 0 0 1 16 0") }
    val Plus: ImageVector by lazy { outline("Plus", "M12 5v14M5 12h14") }
    val Bell: ImageVector by lazy { outline("Bell", "M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9", "M10 21h4") }
    val Map: ImageVector by lazy { outline("Map", "m3 6 6-3 6 3 6-3v15l-6 3-6-3-6 3z", "M9 3v15M15 6v15") }
    val Phone: ImageVector by lazy { outline("Phone", "M22 16.92v3a2 2 0 0 1-2.18 2 19.8 19.8 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6A19.8 19.8 0 0 1 2.12 4.18 2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72c.13.96.36 1.9.69 2.8a2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45c.9.33 1.84.56 2.8.69A2 2 0 0 1 22 16.92z") }
    val Check: ImageVector by lazy { outline("Check", "m5 12 4 4L19 6") }
    val ChevronRight: ImageVector by lazy { outline("ChevronRight", "m9 18 6-6-6-6") }
    val ArrowBack: ImageVector by lazy { outline("ArrowBack", "m15 18-6-6 6-6") }
    val Search: ImageVector by lazy { outline("Search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0", "m20 20-4-4") }
    val Calendar: ImageVector by lazy { outline("Calendar", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2z", "M16 3v4M8 3v4M3 10h18") }
    val Clock: ImageVector by lazy { outline("Clock", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 7v5l3 2") }
    val Pin: ImageVector by lazy { outline("Pin", "M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 1 1 16 0z", "M9.5 10a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0") }
    val Warning: ImageVector by lazy { outline("Warning", "M10.3 3.7 2.2 18a2 2 0 0 0 1.8 3h16a2 2 0 0 0 1.8-3L13.7 3.7a2 2 0 0 0-3.4 0z", "M12 9v4M12 17h.01") }
    val More: ImageVector by lazy { outline("More", "M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0") }
    val Edit: ImageVector by lazy { outline("Edit", "M12 20h9", "m16.5 3.5 4 4L8 20l-5 1 1-5z") }
    val Shield: ImageVector by lazy { outline("Shield", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "m9 12 2 2 4-4") }
    val Settings: ImageVector by lazy { outline("Settings", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M19.4 15a1.7 1.7 0 0 0 .34 1.88l.06.06-2.83 2.83-.06-.06a1.7 1.7 0 0 0-1.88-.34 1.7 1.7 0 0 0-1.03 1.56V21h-4v-.08A1.7 1.7 0 0 0 9 19.37a1.7 1.7 0 0 0-1.88.34l-.06.06-2.83-2.83.06-.06A1.7 1.7 0 0 0 4.63 15 1.7 1.7 0 0 0 3.08 14H3v-4h.08A1.7 1.7 0 0 0 4.63 9a1.7 1.7 0 0 0-.34-1.88l-.06-.06 2.83-2.83.06.06A1.7 1.7 0 0 0 9 4.63h.01A1.7 1.7 0 0 0 10 3.08V3h4v.08A1.7 1.7 0 0 0 15 4.63a1.7 1.7 0 0 0 1.88-.34l.06-.06 2.83 2.83-.06.06A1.7 1.7 0 0 0 19.37 9v.01A1.7 1.7 0 0 0 20.92 10H21v4h-.08A1.7 1.7 0 0 0 19.4 15z") }
    val Close: ImageVector by lazy { outline("Close", "M18 6 6 18M6 6l12 12") }
    val Lock: ImageVector by lazy { outline("Lock", "M6 11h12a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z", "M8 11V7a4 4 0 0 1 8 0v4") }
    val Gallery: ImageVector by lazy { outline("Gallery", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z", "M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21") }
    val Camera: ImageVector by lazy { outline("Camera", "M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z", "M9 13a3 3 0 1 0 6 0a3 3 0 1 0 -6 0") }
    val Trash: ImageVector by lazy { outline("Trash", "M3 6h18M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2") }
    val Moon: ImageVector by lazy { outline("Moon", "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z") }
    val Refresh: ImageVector by lazy { outline("Refresh", "M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5") }

    /** App logo mark: a stethoscope whose chest piece is a check badge (doctor + visits managed).
     *  Filled, with real cut-outs. Draw it white on the brand gradient (see AppLogo). */
    val LogoMark: ImageVector by lazy { filled("LogoMark", "M3.84 2.31L3.65 2.07 3.41 1.88 3.14 1.74 2.85 1.65 2.55 1.62 2.25 1.65 1.96 1.74 1.69 1.88 1.45 2.07 1.26 2.31 1.12 2.57 1.03 2.87 1 3.17 1.03 3.47 1.12 3.76 1.26 4.03 1.45 4.27 1.54 4.34 1.46 4.6 1.43 4.81 1.43 8.81 1.45 9.15 1.48 9.53 1.55 9.98 1.64 10.35 1.73 10.64 1.86 11 2.02 11.35 2.2 11.69 2.4 12.01 2.62 12.32 2.85 12.62 3.16 12.95 3.44 13.21 3.74 13.45 3.99 13.63 4.31 13.83 4.65 14.01 4.99 14.17 5.35 14.31 5.71 14.42 6.14 14.52 6.14 15.39 6.15 15.88 6.2 16.34 6.26 16.72 6.37 17.17 6.52 17.67 6.68 18.1 6.87 18.52 7.05 18.86 7.33 19.31 7.6 19.68 7.85 19.97 8.21 20.36 8.49 20.62 8.84 20.92 9.27 21.22 9.66 21.46 10 21.65 10.49 21.86 10.85 22 11.28 22.14 11.8 22.26 12.18 22.32 12.63 22.37 13.16 22.38 13.55 22.37 14 22.33 14.53 22.24 14.9 22.15 15.34 22.02 15.84 21.84 16.19 21.68 16.59 21.46 17.04 21.18 17.41 20.92 17.77 20.62 18.05 20.36 18.36 20.03 18.65 19.68 18.92 19.31 19.2 18.86 19.42 18.45 19.6 18.03 19.74 17.67 19.87 17.24 19.98 16.79 20.06 16.34 20.1 15.88 20.12 15.39 20.12 12.86 20.53 12.74 21.22 12.37 21.83 11.87 22.33 11.26 22.7 10.57 22.92 9.82 23 9.04 22.92 8.27 22.7 7.52 22.33 6.82 21.83 6.22 21.22 5.72 20.53 5.35 19.78 5.13 19 5.05 18.22 5.13 17.48 5.35 16.78 5.72 16.18 6.22 15.68 6.82 15.31 7.52 15.09 8.27 15.01 9.04 15.09 9.82 15.31 10.57 15.68 11.26 16.18 11.87 16.78 12.37 17.48 12.74 17.89 12.86 17.88 15.7 17.85 16.01 17.8 16.32 17.73 16.62 17.63 16.92 17.52 17.21 17.4 17.5 17.25 17.77 17.09 18.03 16.9 18.29 16.71 18.53 16.49 18.76 16.27 18.97 16.03 19.17 15.77 19.35 15.51 19.51 15.23 19.66 14.95 19.79 14.66 19.9 14.36 19.99 14.06 20.06 13.75 20.11 13.44 20.14 13.13 20.15 12.82 20.14 12.51 20.11 12.2 20.06 11.9 19.99 11.6 19.9 11.31 19.79 11.02 19.66 10.75 19.51 10.48 19.35 10.23 19.17 9.99 18.97 9.76 18.76 9.55 18.53 9.35 18.29 9.17 18.03 9.01 17.77 8.86 17.5 8.73 17.21 8.62 16.92 8.53 16.62 8.46 16.32 8.41 16.01 8.38 15.7 8.37 14.52 8.72 14.44 9.09 14.33 9.44 14.2 9.79 14.04 10.13 13.87 10.45 13.67 10.82 13.4 11.11 13.16 11.39 12.9 11.65 12.62 11.89 12.32 12.07 12.07 12.27 11.75 12.45 11.42 12.61 11.07 12.75 10.71 12.88 10.28 12.96 9.91 13.02 9.53 13.05 9.23 13.07 8.81 13.07 4.81 13.05 4.6 12.96 4.34 13.05 4.27 13.24 4.03 13.39 3.76 13.47 3.47 13.5 3.17 13.47 2.87 13.39 2.57 13.24 2.31 13.05 2.07 12.81 1.88 12.55 1.74 12.26 1.65 11.95 1.62 11.65 1.65 11.36 1.74 11.09 1.88 10.86 2.07 10.66 2.31 10.52 2.57 10.43 2.87 10.4 3.17 10.43 3.47 10.52 3.76 10.66 4.03 10.86 4.27 10.95 4.34 10.86 4.6 10.84 4.81 10.83 9.04 10.77 9.51 10.65 9.96 10.47 10.39 10.23 10.8 10.1 10.99 9.95 11.17 9.62 11.5 9.24 11.79 8.84 12.02 8.62 12.12 8.18 12.27 7.72 12.36 7.25 12.39 6.78 12.36 6.55 12.32 6.1 12.2 5.67 12.02 5.26 11.79 4.89 11.5 4.72 11.34 4.41 10.99 4.15 10.6 3.94 10.18 3.86 9.96 3.74 9.51 3.68 9.04 3.67 4.81 3.65 4.6 3.56 4.34 3.65 4.27 3.84 4.03 3.98 3.76 4.07 3.47 4.1 3.17 4.07 2.87 3.98 2.57ZM16.75 9.66L16.67 9.56 16.61 9.46 16.58 9.34 16.57 9.22 16.58 9.1 16.61 8.98 16.67 8.88 16.75 8.78 16.84 8.71 16.95 8.65 17.06 8.62 17.18 8.6 17.3 8.62 17.42 8.65 17.53 8.71 17.62 8.78 18.41 9.57 20.44 7.44 20.53 7.36 20.64 7.31 20.75 7.27 20.87 7.25 20.99 7.26 21.11 7.29 21.22 7.35 21.31 7.42 21.39 7.51 21.45 7.62 21.49 7.74 21.5 7.86 21.49 7.98 21.46 8.09 21.41 8.2 21.33 8.3 18.86 10.88 18.77 10.96 18.66 11.02 18.55 11.06 18.42 11.07 18.3 11.06 18.18 11.03 18.08 10.97 17.98 10.89Z") }

    private fun filled(name: String, d: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(d), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black))
            .build()

    private fun outline(name: String, vararg paths: String): ImageVector {
        val builder = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        paths.forEach { d ->
            builder.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }
}