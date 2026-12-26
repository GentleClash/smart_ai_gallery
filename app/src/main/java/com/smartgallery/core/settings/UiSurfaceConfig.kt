package com.smartgallery.core.settings

/**
 * Rendering style for chrome surfaces, menus, sheets, and dialogs.
 */
enum class UiSurfaceStyle {
    MATERIAL,
    LIQUID_GLASS
}

/**
 * Centralized registry of every chrome bar, sub-menu, sheet, and dialog in the app.
 * Flip any entry in [UiSurfaceConfig] to change its surface style globally.
 */
enum class UiChromeElement {
    TOP_BAR,
    BOTTOM_NAV,
    SELECTION_BAR,
    ALBUM_ACTION_BAR,
    VIEWER_BOTTOM_BAR,
    TOP_OVERFLOW_MENU,
    SEARCH_SCREEN,
    MOVE_SHEET,
    COPY_SHEET,
    VIEWER_MORE_SHEET,
    VAULT_CONFIRM,
    TRASH_CONFIRM,
    DESELECT_CONFIRM,
    ALBUM_RENAME_DIALOG,
    TOAST
}

/**
 * Single source of truth for which sub-menus and chrome elements use Liquid Glass
 * versus plain Material 3. Keeps text-heavy menus and confirmations readable.
 */
object UiSurfaceConfig {

    private val defaultStyles: Map<UiChromeElement, UiSurfaceStyle> = mapOf(
        // Floating navigation & compact action pills (opt-in Liquid Glass)
        UiChromeElement.TOP_BAR to UiSurfaceStyle.LIQUID_GLASS,
        UiChromeElement.BOTTOM_NAV to UiSurfaceStyle.LIQUID_GLASS,
        UiChromeElement.SELECTION_BAR to UiSurfaceStyle.LIQUID_GLASS,
        UiChromeElement.ALBUM_ACTION_BAR to UiSurfaceStyle.LIQUID_GLASS,
        UiChromeElement.VIEWER_BOTTOM_BAR to UiSurfaceStyle.LIQUID_GLASS,
        UiChromeElement.TOAST to UiSurfaceStyle.LIQUID_GLASS,

        // Menus, sheets, search, and confirmations (always plain Material 3)
        UiChromeElement.TOP_OVERFLOW_MENU to UiSurfaceStyle.MATERIAL,
        UiChromeElement.SEARCH_SCREEN to UiSurfaceStyle.MATERIAL,
        UiChromeElement.MOVE_SHEET to UiSurfaceStyle.MATERIAL,
        UiChromeElement.COPY_SHEET to UiSurfaceStyle.MATERIAL,
        UiChromeElement.VIEWER_MORE_SHEET to UiSurfaceStyle.MATERIAL,
        UiChromeElement.VAULT_CONFIRM to UiSurfaceStyle.MATERIAL,
        UiChromeElement.TRASH_CONFIRM to UiSurfaceStyle.MATERIAL,
        UiChromeElement.DESELECT_CONFIRM to UiSurfaceStyle.MATERIAL,
        UiChromeElement.ALBUM_RENAME_DIALOG to UiSurfaceStyle.MATERIAL
    )

    fun styleFor(
        element: UiChromeElement,
        liquidGlassEnabled: Boolean,
        viewerControlsLiquidGlass: Boolean = false
    ): UiSurfaceStyle {
        if (!liquidGlassEnabled) return UiSurfaceStyle.MATERIAL
        if (element == UiChromeElement.VIEWER_BOTTOM_BAR && !viewerControlsLiquidGlass) {
            return UiSurfaceStyle.MATERIAL
        }
        return defaultStyles[element] ?: UiSurfaceStyle.MATERIAL
    }

    fun usesLiquidGlass(
        element: UiChromeElement,
        liquidGlassEnabled: Boolean,
        viewerControlsLiquidGlass: Boolean = false
    ): Boolean = styleFor(element, liquidGlassEnabled, viewerControlsLiquidGlass) == UiSurfaceStyle.LIQUID_GLASS
}
