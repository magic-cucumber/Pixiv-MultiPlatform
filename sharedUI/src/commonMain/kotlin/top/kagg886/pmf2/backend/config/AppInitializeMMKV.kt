package top.kagg886.pmf2.backend.config

import top.kagg886.mkmb.MMKV
import top.kagg886.mkmb.ext.flow
import top.kagg886.mkmb.ext.mmkvWithID

/**
 * ================================================
 * Author:     iveou
 * Created on: 2026/12/21 16:59
 * ================================================
 */
object AppInitializeMMKV: MMKV by MMKV.mmkvWithID("default-settings") {
    val initialized = flow("initialized",true)
}
