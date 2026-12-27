package com.mie.kreaworkbench.ui.theme

enum class ThemeKind(val id: String) { GLASS("glass"), CLASSIC("classic"), PILE("pile") }

/** 读取存储值：认 "classic" / "pile"，其它一切（含 null、空串、未知值）回落毛玻璃。 */
fun resolveThemeKind(raw: String?): ThemeKind = when (raw) {
    ThemeKind.CLASSIC.id -> ThemeKind.CLASSIC
    ThemeKind.PILE.id -> ThemeKind.PILE
    else -> ThemeKind.GLASS
}

/** r70 经典风格的配色。id 落盘，不许改；BLUE 是 r46 起的那套蓝。 */
enum class ThemePalette(val id: String) {
    BLUE("blue"),
    DARKROOM("darkroom"),
    SAKURA("sakura"),
    LILAC("lilac"),
}

/** 读取存储值：认不出的一切（含 null、空串、未知值）回落蓝。 */
fun resolvePalette(raw: String?): ThemePalette =
    ThemePalette.entries.firstOrNull { it.id == raw } ?: ThemePalette.BLUE

/** 外观页的行，顺序即显示顺序。 */
enum class AppearanceRow { STYLE, THEME, PALETTE, LANGUAGE, DYNAMIC, AMOLED, BLUR }

/**
 * 外观页要显示哪些行：
 *  - 风格、语言永远显示；
 *  - 经典：主题（浅/深/跟随）、配色、动态取色（API 31+ 才有）、纯黑深色 —— 这几项只在经典下生效；
 *  - 配色在动态取色生效时（开着且 API 31+）隐藏：那时颜色由系统壁纸决定；
 *  - 毛玻璃：模糊效果 —— 只在毛玻璃下生效。
 * 隐藏的行不删存储值，切回来仍是原来的选择。
 * r51：「即时预览」不再属于外观页，开关挪到生成页「更多设置」抽屉（存储键不变）。
 */
fun appearanceRows(kind: ThemeKind, sdkInt: Int, dynamicOn: Boolean = false): List<AppearanceRow> = buildList {
    add(AppearanceRow.STYLE)
    if (kind == ThemeKind.CLASSIC || kind == ThemeKind.PILE) {
        add(AppearanceRow.THEME)
        if (kind == ThemeKind.CLASSIC && !(dynamicOn && sdkInt >= 31)) add(AppearanceRow.PALETTE)
    }
    add(AppearanceRow.LANGUAGE)
    if (kind == ThemeKind.CLASSIC) {
        if (sdkInt >= 31) add(AppearanceRow.DYNAMIC)
        add(AppearanceRow.AMOLED)
    } else if (kind == ThemeKind.PILE) {
        add(AppearanceRow.AMOLED)
    } else {
        add(AppearanceRow.BLUR)
    }
}
