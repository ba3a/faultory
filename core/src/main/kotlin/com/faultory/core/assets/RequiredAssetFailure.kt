package com.faultory.core.assets

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetDescriptor
import com.badlogic.gdx.assets.AssetErrorListener
import com.badlogic.gdx.utils.GdxRuntimeException

/**
 * Keeps the load failure of the asset at [path], which the game cannot run without, so that boot
 * can say so on screen. Any other failed asset still throws, as without a listener.
 */
class RequiredAssetFailure(val path: String) : AssetErrorListener {
    var cause: Throwable? = null
        private set

    override fun error(asset: AssetDescriptor<*>, throwable: Throwable) {
        if (asset.fileName != path) throw GdxRuntimeException(throwable)
        cause = throwable
        Gdx.app?.error("RequiredAssetFailure", "Required asset '$path' is missing or broken.", throwable)
    }
}
