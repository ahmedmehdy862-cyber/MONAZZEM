package com.focusstudy.poc

/**
 * One shared source for the clearance between the floating + button, the bottom dock and the
 * scrollable content. Previously three unrelated hard-coded values let long task cards slip under
 * the FAB and the navigation bar.
 */
internal object LayoutSpec {
    const val DOCK_HEIGHT_DP = 76f
    const val DOCK_BOTTOM_DP = 10f
    const val FAB_SIZE_DP = 58f
    const val GAP_DP = 16f

    /** Distance from the screen bottom to the FAB's bottom edge. */
    val FAB_BOTTOM_DP: Float = DOCK_HEIGHT_DP + DOCK_BOTTOM_DP + GAP_DP

    /** Bottom padding for scrollable content so the last card clears the FAB completely. */
    // 0.35.2: the viewport already ends above the FAB (CONTENT_ABOVE_DOCK_DP), so each screen
    // only needs a small breathing gap. Adding the full FAB clearance here as well stacked
    // ~260dp of dead space and cut cards off early on shorter phones (Ahmed's real phone).
    val CONTENT_BOTTOM_DP: Float = GAP_DP

    /**
     * Clearance above the dock reserved on the CONTENT viewport of bottom-tab screens.
     * contentPadding alone only helps long lists: a short list flows into the FAB zone
     * without ever scrolling, so the viewport itself must end above the FAB's top edge.
     */
    val CONTENT_ABOVE_DOCK_DP: Float = GAP_DP + FAB_SIZE_DP + GAP_DP
}
