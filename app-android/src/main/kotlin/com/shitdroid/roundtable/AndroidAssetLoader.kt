package com.shitdroid.roundtable

import android.content.Context
import android.content.res.AssetManager
import com.shitdroid.roundtable.server.AssetLoader
import java.io.IOException

/** Serves files bundled under assets/web/ inside the APK. */
class AndroidAssetLoader(context: Context) : AssetLoader {
    private val assets: AssetManager = context.applicationContext.assets

    override fun load(path: String): ByteArray? {
        return try {
            assets.open("web/$path").use { it.readBytes() }
        } catch (_: IOException) {
            null
        }
    }
}
