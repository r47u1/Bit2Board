# The Theme Designer is discovered reflectively by ThemeDesignerRegistry (core:theme).
# Keep the implementation object and its singleton field so R8 does not strip/rename it.
-keep class com.r47u.bit2board.feature.themedesigner.ThemeDesignerFeatureImpl {
    public static ** INSTANCE;
}

