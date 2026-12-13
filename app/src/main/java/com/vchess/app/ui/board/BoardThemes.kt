package com.vchess.app.ui.board

import androidx.compose.ui.graphics.Color

data class BoardTheme(
    val id: String,
    val name: String,
    val light: Color,
    val dark: Color,
    val frame: List<Color>,
    val grain: Float,          // 0 = flat, 1 = strong wood grain
    val marble: Boolean = false,
    val coordLight: Color = dark,
    val coordDark: Color = light,
    /** Surface pattern drawn on top of the base colours: "" (none), felt, blueprint or slate. */
    val pattern: String = "",
)

object BoardThemes {
    val all = listOf(
        BoardTheme("walnut", "Royal Walnut", Color(0xFFE8C99B), Color(0xFF9C6B3F),
            listOf(Color(0xFF5A3418), Color(0xFF2E1A0C), Color(0xFF6B4122)), 1f),
        BoardTheme("maple", "Maple & Cherry", Color(0xFFF3DDB3), Color(0xFFB5704A),
            listOf(Color(0xFF7B3F22), Color(0xFF4A2412), Color(0xFF8E5030)), 0.85f),
        BoardTheme("ebony", "Ebony & Birch", Color(0xFFE6D5BC), Color(0xFF4B3A33),
            listOf(Color(0xFF1E1714), Color(0xFF0D0A09), Color(0xFF2E2420)), 0.9f),
        BoardTheme("teak", "Tournament Teak", Color(0xFFDDB27C), Color(0xFF8A5A2E),
            listOf(Color(0xFF3F2714), Color(0xFF1F130A), Color(0xFF55361C)), 1f),
        BoardTheme("marble", "Carrara Marble", Color(0xFFEDEBE6), Color(0xFF8D949C),
            listOf(Color(0xFF3B3F45), Color(0xFF1C1E22), Color(0xFF4C5158)), 0f, marble = true),
        BoardTheme("emerald", "Emerald Club", Color(0xFFEEEED2), Color(0xFF769656),
            listOf(Color(0xFF2E3B22), Color(0xFF151C10), Color(0xFF3C4C2C)), 0f),
        BoardTheme("midnight", "Midnight Neon", Color(0xFF9FA8DA), Color(0xFF3949AB),
            listOf(Color(0xFF1A1F4A), Color(0xFF0A0C1F), Color(0xFF283070)), 0.2f),
        BoardTheme("felt", "Club Felt", Color(0xFFE4DCC3), Color(0xFF3F7D55),
            listOf(Color(0xFF243A2C), Color(0xFF131F17), Color(0xFF2E4A37)), 0f, pattern = "felt"),
        BoardTheme("blueprint", "Blueprint", Color(0xFF3A6BAE), Color(0xFF244B85),
            listOf(Color(0xFF173360), Color(0xFF0C1C38), Color(0xFF1D3D72)), 0f, pattern = "blueprint",
            coordLight = Color(0xFFDCE8FF), coordDark = Color(0xFFDCE8FF)),
        BoardTheme("slate", "Slate Stone", Color(0xFFB7BDC6), Color(0xFF5B6371),
            listOf(Color(0xFF2E333B), Color(0xFF181B20), Color(0xFF3A4049)), 0f, pattern = "slate"),
        // Accessibility: maximum light/dark separation, flat squares, bold coordinates.
        BoardTheme("contrast", "High Contrast", Color(0xFFFFFFFF), Color(0xFF2B5BA8),
            listOf(Color(0xFF000000), Color(0xFF000000), Color(0xFF000000)), 0f,
            coordLight = Color(0xFF0B2350), coordDark = Color(0xFFFFFFFF)),
    )
    fun of(id: String) = all.firstOrNull { it.id == id } ?: all.first()
}

data class PieceTheme(val id: String, val name: String,
                      val lightTop: Color, val lightBottom: Color, val darkTop: Color, val darkBottom: Color,
                      val outline: Color, val highlight: Color, val lightOutline: Color = outline,
                      /** When set, pieces come from assets/pieces/<assetSet>/<code>.svg instead of the shaded Cburnett paths. */
                      val assetSet: String? = null)

object PieceThemes {
    val all = listOf(
        PieceTheme("chessnut", "Chessnut", Color.White, Color.White, Color.Black, Color.Black, Color.Black, Color.White, assetSet = "chessnut"),
        PieceTheme("merida", "Merida", Color.White, Color.White, Color.Black, Color.Black, Color.Black, Color.White, assetSet = "merida"),
        PieceTheme("fantasy", "Fantasy", Color.White, Color.White, Color.Black, Color.Black, Color.Black, Color.White, assetSet = "fantasy"),
        PieceTheme("classic", "Ivory & Ebony", Color(0xFFFFFDF5), Color(0xFFD9C7A5), Color(0xFF505050), Color(0xFF0E0E0E),
            Color(0xFF151515), Color(0xFFECECEC)),
        PieceTheme("royal", "Gold & Onyx", Color(0xFFFFF1B8), Color(0xFFD9A52E), Color(0xFF3C3550), Color(0xFF0D0A16),
            Color(0xFF2A1C05), Color(0xFFE9B949)),
        PieceTheme("crystal", "Crystal & Ruby", Color(0xFFF1FBFF), Color(0xFF9FD3EA), Color(0xFFB0303C), Color(0xFF3B0710),
            Color(0xFF0E2430), Color(0xFFFFC2C8), lightOutline = Color(0xFF1F4A5E)),
        PieceTheme("flat", "Tournament Flat", Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFF000000), Color(0xFF000000),
            Color(0xFF000000), Color(0xFFECECEC)),
    )
    fun of(id: String) = all.firstOrNull { it.id == id } ?: all.first()
}
