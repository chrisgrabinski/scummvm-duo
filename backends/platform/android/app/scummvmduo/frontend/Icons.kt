package app.scummvmduo.frontend

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Icons from Lucide (https://lucide.dev, ISC License, Copyright (c) Lucide
 * Icons and Contributors): their 24 x 24 outlines with a 2 px round stroke.
 * The tint of the Icon that draws them gives their colour.
 */
object Lucide {
	private fun icon(name: String, vararg paths: String, filled: Boolean = false): ImageVector {
		val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
		for (d in paths)
			builder.addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black),
				fill = if (filled) SolidColor(Color.Black) else null,
				strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
		return builder.build()
	}

	val Search by lazy { icon("search",
		"m21 21-4.34-4.34",
		"M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0",
	) }
	val Settings by lazy { icon("settings",
		"M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915",
		"M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
	) }
	val FolderPlus by lazy { icon("folder-plus",
		"M12 10v6",
		"M9 13h6",
		"M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
	) }
	val SquareTerminal by lazy { icon("square-terminal",
		"m7 11 2-2-2-2",
		"M11 13h4",
		"M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z",
	) }
	val ArrowLeft by lazy { icon("arrow-left",
		"m12 19-7-7 7-7",
		"M19 12H5",
	) }
	val Check by lazy { icon("check",
		"M20 6 9 17l-5-5",
	) }
	val Trash by lazy { icon("trash",
		"M10 11v6",
		"M14 11v6",
		"M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
		"M3 6h18",
		"M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2",
	) }
	val Star by lazy { icon("star", "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.12 2.12 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.12 2.12 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.12 2.12 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.12 2.12 0 0 0 1.597-1.16z") }
	val StarFilled by lazy { icon("star-filled", "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.12 2.12 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.12 2.12 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.12 2.12 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.12 2.12 0 0 0 1.597-1.16z", filled = true) }
	val Info by lazy { icon("info",
		"M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0",
		"M12 16v-4",
		"M12 8h.01",
	) }
	val RefreshCw by lazy { icon("refresh-cw",
		"M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
		"M21 3v5h-5",
		"M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
		"M8 16H3v5",
	) }
	val ExternalLink by lazy { icon("external-link",
		"M15 3h6v6",
		"M10 14 21 3",
		"M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6",
	) }
}
