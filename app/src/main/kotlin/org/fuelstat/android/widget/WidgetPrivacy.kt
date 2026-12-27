package org.fuelstat.android.widget

import android.content.Context

/** True while amounts must not appear outside the app. The app lock (#34) decides here once it exists. */
@Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant")
fun hideAmounts(context: Context): Boolean = false
