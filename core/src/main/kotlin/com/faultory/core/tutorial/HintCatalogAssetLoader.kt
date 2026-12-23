package com.faultory.core.tutorial

import com.badlogic.gdx.assets.loaders.FileHandleResolver
import com.faultory.core.content.JsonAsynchronousAssetLoader

class HintCatalogAssetLoader(resolver: FileHandleResolver) :
    JsonAsynchronousAssetLoader<HintCatalog>(resolver, HintCatalog.serializer())
