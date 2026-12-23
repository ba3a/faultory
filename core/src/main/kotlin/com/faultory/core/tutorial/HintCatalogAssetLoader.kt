package com.faultory.core.tutorial

import com.badlogic.gdx.assets.AssetLoaderParameters
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.assets.loaders.FileHandleResolver
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.content.JsonAsynchronousAssetLoader

/** Rejects duplicate hint ids here and not in the model, so that the editor can open such a file. */
class HintCatalogAssetLoader(resolver: FileHandleResolver) :
    JsonAsynchronousAssetLoader<HintCatalog>(resolver, HintCatalog.serializer()) {

    override fun loadSync(
        manager: AssetManager,
        fileName: String,
        file: FileHandle,
        parameter: AssetLoaderParameters<HintCatalog>?
    ): HintCatalog {
        val catalog = super.loadSync(manager, fileName, file, parameter)
        val repeated = catalog.hints.groupBy { it.id }.filterValues { it.size > 1 }.keys
        check(repeated.isEmpty()) { "$fileName repeats the hint ids ${repeated.joinToString()}" }
        return catalog
    }
}
